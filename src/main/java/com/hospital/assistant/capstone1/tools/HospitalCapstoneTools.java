package com.hospital.assistant.capstone1.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class HospitalCapstoneTools {

    private static final Logger log = LoggerFactory.getLogger(HospitalCapstoneTools.class);

    // Lightweight nested records keep everything self-contained without extra DTO files
    public record DoctorSchedule(String name, String department, List<String> availableDays, String timing, int feeInr) {}
    public record AppointmentRecord(String bookingRef, String patientName, String doctorName, String department, String day, String status) {}
    public record ApprovalTicket(String approvalId, String actionType, String bookingRef, String requestedBy, String reason, String status, String reviewerNotes, Instant createdAt, Instant decidedAt) {}

    private final List<DoctorSchedule> doctorRoster = List.of(
            new DoctorSchedule("Dr. Ananya Sharma", "Cardiology", List.of("Monday", "Wednesday", "Friday"), "9:00 AM - 1:00 PM", 1200),
            new DoctorSchedule("Dr. Vikram Menon", "Cardiology", List.of("Tuesday", "Thursday", "Saturday"), "2:00 PM - 6:00 PM", 1100),
            new DoctorSchedule("Dr. Meera Nair", "General Medicine", List.of("Monday", "Tuesday", "Thursday", "Saturday"), "10:00 AM - 4:00 PM", 700),
            new DoctorSchedule("Dr. Rohan Kulkarni", "Orthopedics", List.of("Wednesday", "Friday", "Saturday"), "11:00 AM - 3:00 PM", 1000)
    );

    private final Map<String, AppointmentRecord> appointments = new ConcurrentHashMap<>();
    private final Map<String, ApprovalTicket> approvalQueue = new ConcurrentHashMap<>();

    public HospitalCapstoneTools() {
        // Seed one confirmed appointment so status lookup and HITL cancellation can be tested immediately
        appointments.put("APT-901", new AppointmentRecord(
                "APT-901", "Harsha", "Dr. Ananya Sharma", "Cardiology", "Monday", "CONFIRMED"
        ));
    }

    // ==================== 1. READ TOOL: DOCTOR AVAILABILITY ====================
    @Tool(description = "Find available doctors, working days, shift timings, and consultation fees for a given medical department (e.g., Cardiology, General Medicine, Orthopedics).")
    public List<DoctorSchedule> findDoctorsByDepartment(
            @ToolParam(description = "Medical department name such as Cardiology, General Medicine, or Orthopedics") String department
    ) {
        log.info("TOOL -> findDoctorsByDepartment(department='{}')", department);
        if (department == null || department.isBlank()) {
            return doctorRoster;
        }
        return doctorRoster.stream()
                .filter(d -> d.department().equalsIgnoreCase(department.trim()))
                .toList();
    }

    // ==================== 2. VALIDATED WRITE TOOL: PROVISIONAL BOOKING ====================
    @Tool(description = "Book a provisional consultation appointment with a specific doctor. Requires patientName, doctorName, department, and preferredDay.")
    public String bookProvisionalAppointment(
            @ToolParam(description = "Full name of the patient") String patientName,
            @ToolParam(description = "Full name of the doctor (e.g., Dr. Ananya Sharma)") String doctorName,
            @ToolParam(description = "Department name (e.g., Cardiology)") String department,
            @ToolParam(description = "Preferred day of the week (e.g., Monday)") String preferredDay
    ) {
        log.info("TOOL -> bookProvisionalAppointment(patient='{}', doctor='{}', day='{}')", patientName, doctorName, preferredDay);

        DoctorSchedule matchedDoctor = doctorRoster.stream()
                .filter(d -> d.name().equalsIgnoreCase(doctorName.trim()))
                .findFirst()
                .orElse(null);

        if (matchedDoctor == null) {
            return "BOOKING_FAILED: Doctor '" + doctorName + "' does not exist in the hospital roster.";
        }

        boolean worksOnDay = matchedDoctor.availableDays().stream()
                .anyMatch(d -> d.equalsIgnoreCase(preferredDay.trim()));

        if (!worksOnDay) {
            return String.format(
                    "BOOKING_FAILED: %s (%s) is NOT available on %s. Available days are: %s (%s).",
                    matchedDoctor.name(), matchedDoctor.department(), preferredDay,
                    matchedDoctor.availableDays(), matchedDoctor.timing()
            );
        }

        String refId = "APT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        AppointmentRecord record = new AppointmentRecord(
                refId, patientName.trim(), matchedDoctor.name(), matchedDoctor.department(), preferredDay.trim(), "PROVISIONAL_CONFIRMED"
        );
        appointments.put(refId, record);

        return String.format(
                "BOOKING_CONFIRMED: Reference=%s, Patient=%s, Doctor=%s, Department=%s, Day=%s, Timing=%s, Fee=₹%d",
                record.bookingRef(), record.patientName(), record.doctorName(),
                record.department(), record.day(), matchedDoctor.timing(), matchedDoctor.feeInr()
        );
    }

    // ==================== 3. READ TOOL: APPOINTMENT STATUS ====================
    @Tool(description = "Check the current status and details of an existing appointment using its booking reference ID (e.g., APT-901).")
    public String checkAppointmentStatus(
            @ToolParam(description = "Appointment booking reference ID starting with APT-") String bookingReference
    ) {
        log.info("TOOL -> checkAppointmentStatus(ref='{}')", bookingReference);
        if (bookingReference == null || bookingReference.isBlank()) {
            return "STATUS_NOT_FOUND: Please provide a valid booking reference ID (e.g., APT-901).";
        }
        AppointmentRecord record = appointments.get(bookingReference.trim().toUpperCase());
        if (record == null) {
            return "STATUS_NOT_FOUND: No appointment found with reference " + bookingReference;
        }
        return String.format(
                "Appointment %s for %s with %s (%s on %s) has current status: %s",
                record.bookingRef(), record.patientName(), record.doctorName(),
                record.department(), record.day(), record.status()
        );
    }

    // ==================== 4. HIGH-RISK HITL TOOL: QUEUE CANCELLATION ====================
    @Tool(description = "Submit a high-risk request to cancel an existing appointment. Does NOT cancel immediately; queues an approval ticket for a human Front-Desk Supervisor.")
    public String requestAppointmentCancellation(
            @ToolParam(description = "Appointment booking reference ID (e.g., APT-901)") String bookingReference,
            @ToolParam(description = "Reason provided by the patient for cancelling") String reason
    ) {
        log.warn("HITL TOOL -> requestAppointmentCancellation(ref='{}', reason='{}')", bookingReference, reason);
        String key = bookingReference != null ? bookingReference.trim().toUpperCase() : "";
        AppointmentRecord existing = appointments.get(key);

        if (existing == null) {
            return "CANCELLATION_FAILED: Appointment " + bookingReference + " was not found.";
        }
        if ("CANCELLED_APPROVED".equals(existing.status())) {
            return "ALREADY_CANCELLED: Appointment " + key + " is already cancelled.";
        }

        String approvalId = "APR-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        ApprovalTicket ticket = new ApprovalTicket(
                approvalId,
                "CANCEL_APPOINTMENT",
                existing.bookingRef(),
                existing.patientName(),
                (reason != null && !reason.isBlank()) ? reason : "Patient requested cancellation",
                "PENDING_APPROVAL",
                null,
                Instant.now(),
                null
        );
        approvalQueue.put(approvalId, ticket);

        return String.format(
                "ACTION_QUEUED_FOR_APPROVAL: Cancellation of %s is PENDING Front-Desk Supervisor review. Approval Ticket ID: %s. Inform the patient that cancellation takes effect only after supervisor approval.",
                existing.bookingRef(), approvalId
        );
    }

    // ==================== 5. HUMAN SUPERVISOR METHODS (NON-LLM) ====================
    public List<ApprovalTicket> getPendingApprovals() {
        return approvalQueue.values().stream()
                .filter(t -> "PENDING_APPROVAL".equals(t.status()))
                .toList();
    }

    public ApprovalTicket decideApproval(String approvalId, boolean approved, String reviewerName, String notes) {
        String key = approvalId.trim().toUpperCase();
        ApprovalTicket existing = approvalQueue.get(key);
        if (existing == null) {
            throw new IllegalArgumentException("Approval ticket not found: " + approvalId);
        }
        if (!"PENDING_APPROVAL".equals(existing.status())) {
            throw new IllegalStateException("Ticket " + key + " is already finalized: " + existing.status());
        }

        String finalStatus = approved ? "APPROVED" : "REJECTED";
        if (approved && "CANCEL_APPOINTMENT".equals(existing.actionType())) {
            AppointmentRecord appt = appointments.get(existing.bookingRef());
            if (appt != null) {
                appointments.put(appt.bookingRef(), new AppointmentRecord(
                        appt.bookingRef(), appt.patientName(), appt.doctorName(),
                        appt.department(), appt.day(), "CANCELLED_APPROVED"
                ));
            }
        }

        String auditNote = String.format("[%s by %s] %s",
                finalStatus,
                (reviewerName != null && !reviewerName.isBlank()) ? reviewerName : "Supervisor",
                (notes != null ? notes : "")
        );

        ApprovalTicket updated = new ApprovalTicket(
                existing.approvalId(), existing.actionType(), existing.bookingRef(),
                existing.requestedBy(), existing.reason(), finalStatus,
                auditNote, existing.createdAt(), Instant.now()
        );
        approvalQueue.put(key, updated);
        return updated;
    }
}