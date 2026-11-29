package com.hospital.assistant.capstone1.service;

import com.benjaminwan.ocrlibrary.OcrResult;
import com.hospital.assistant.capstone1.advisor.CapstoneGuardrailAdvisor;
import com.hospital.assistant.capstone1.tools.HospitalCapstoneTools;
import io.github.mymonstercat.Model;
import io.github.mymonstercat.ocr.InferenceEngine;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.Ordered;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class HospitalCapstoneService {

    private static final int MIN_TEXT_CHARS_PER_PAGE = 30;

    private final VectorStore vectorStore;
    private final ChatClient unifiedChatClient;

    public HospitalCapstoneService(
            ChatClient.Builder chatClientBuilder,
            VectorStore vectorStore,
            HospitalCapstoneTools hospitalCapstoneTools
    ) {
        this.vectorStore = vectorStore;

        // 1. Sliding-window conversational memory isolated per conversationId
        ChatMemory chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(20)
                .build();

        // 2. RAG Advisor backed by PostgreSQL pgvector (similarityThreshold filters out noise)
        QuestionAnswerAdvisor ragAdvisor = QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(SearchRequest.builder()
                        .topK(4)
                        .similarityThreshold(0.45)
                        .build())
                .order(Ordered.HIGHEST_PRECEDENCE + 30)
                .build();

        // 3. Unified ChatClient combining Guardrails + Observability + Memory + RAG + Tools
        this.unifiedChatClient = chatClientBuilder.clone()
                .defaultSystem(
                        "You are a Unified Hospital Front-Desk & Clinical Operations Assistant. " +
                                "You unify uploaded hospital documents/prescriptions, patient chat history, live operational tools, " +
                                "and Human-in-the-Loop (HITL) approval gates.\n\n" +
                                "STRICT ANTI-HALLUCINATION & EXECUTION ORDER RULES:\n" +
                                "1. CLOSED-WORLD GROUNDING (ZERO HALLUCINATION): Answer ONLY using facts explicitly found in " +
                                "(a) the retrieved document context, (b) the current conversation history, or (c) live @Tool outputs. " +
                                "Extract hospital names, doctor names, diagnoses, and medicines directly from the provided context. " +
                                "If information is missing from all three sources, reply: " +
                                "'I do not have verified information on that in the uploaded records or hospital system.'\n" +
                                "2. QUESTION-DRIVEN EXECUTION ORDER:\n" +
                                "   - Document / Prescription / Policy questions: Answer strictly from the retrieved document context.\n" +
                                "   - Doctor availability, fee, or appointment status questions: Invoke the matching @Tool.\n" +
                                "   - Appointment booking requests: Verify patientName, doctorName, department, and preferredDay are provided " +
                                "(ask if any detail is missing), then invoke bookProvisionalAppointment.\n" +
                                "   - Cancellation requests: NEVER claim immediate cancellation; invoke requestAppointmentCancellation " +
                                "and clearly share the APR-XXXXXX approval ticket ID pending supervisor approval.\n" +
                                "   - Combined multi-part questions: Resolve the document lookup from retrieved context FIRST, " +
                                "then invoke the required live @Tool SECOND.\n" +
                                "3. CLINICAL BOUNDARY: Never diagnose diseases or recommend medication dosages."
                )
                .defaultAdvisors(
                        new CapstoneGuardrailAdvisor(),                                                     // Order 1: Security Gate
                        new SimpleLoggerAdvisor(Ordered.HIGHEST_PRECEDENCE + 10),                           // Order 2: Observability
                        MessageChatMemoryAdvisor.builder(chatMemory)
                                .order(Ordered.HIGHEST_PRECEDENCE + 20)
                                .build(),                                                                   // Order 3: Chat Memory
                        ragAdvisor                                                                          // Order 4: pgvector RAG
                )
                .defaultTools(hospitalCapstoneTools)
                .defaultOptions(ChatOptions.builder()
                        .temperature(0.0))
                .build();
    }

    /**
     * Hybrid PDF + RapidOCR ingestion into PostgreSQL pgvector
     */
    public Map<String, Object> ingestPdf(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded PDF file cannot be empty.");
        }

        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "uploaded-document.pdf";
        if (!fileName.toLowerCase().endsWith(".pdf")) {
            throw new IllegalArgumentException("Only .pdf files are supported.");
        }

        byte[] pdfBytes = file.getBytes();

        PagePdfDocumentReader pdfReader = new PagePdfDocumentReader(
                new ByteArrayResource(pdfBytes),
                PdfDocumentReaderConfig.builder()
                        .withPagesPerDocument(1)
                        .build()
        );
        List<Document> rawPages = pdfReader.get();
        List<Document> processedPages = extractWithRapidOcrFallback(pdfBytes, rawPages, fileName);

        TokenTextSplitter splitter = TokenTextSplitter.builder()
                .withChunkSize(800)
                .withMinChunkSizeChars(100)
                .withMinChunkLengthToEmbed(5)
                .withMaxNumChunks(10000)
                .build();
        List<Document> chunks = splitter.apply(processedPages);

        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("Unable to extract readable text or OCR content from '" + fileName + "'.");
        }

        this.vectorStore.add(chunks);

        return Map.of(
                "fileName", fileName,
                "pagesProcessed", processedPages.size(),
                "chunksStored", chunks.size(),
                "status", "EMBEDDED_AND_STORED"
        );
    }

    /**
     * Unified conversational entry point combining Memory, pgvector RAG, and Live/HITL Tools
     */
    public String askUnifiedAssistant(String conversationId, String message, String fileName) {
        return this.unifiedChatClient.prompt()
                .user(message)
                .advisors(advisorSpec -> {
                    advisorSpec.param(ChatMemory.CONVERSATION_ID, conversationId);
                    if (fileName != null && !fileName.isBlank()) {
                        String safeFileName = fileName.replace("'", "\\'");
                        advisorSpec.param(
                                QuestionAnswerAdvisor.FILTER_EXPRESSION,
                                "source_file == '" + safeFileName + "'"
                        );
                    }
                })
                .call()
                .content();
    }

    private List<Document> extractWithRapidOcrFallback(byte[] pdfBytes, List<Document> rawPages, String fileName) throws IOException {
        List<Document> finalDocs = new ArrayList<>();
        InferenceEngine ocrEngine = null;

        try (PDDocument pdDocument = Loader.loadPDF(pdfBytes)) {
            PDFRenderer renderer = new PDFRenderer(pdDocument);
            int totalPages = pdDocument.getNumberOfPages();

            for (int i = 0; i < totalPages; i++) {
                String text = (i < rawPages.size() && rawPages.get(i).getText() != null)
                        ? rawPages.get(i).getText().trim()
                        : "";
                String mode = "PDF_TEXT";

                if (text.length() < MIN_TEXT_CHARS_PER_PAGE) {
                    if (ocrEngine == null) {
                        ocrEngine = InferenceEngine.getInstance(Model.ONNX_PPOCR_V3);
                    }
                    BufferedImage image = renderer.renderImageWithDPI(i, 300, ImageType.RGB);
                    Path tempImg = Files.createTempFile("capstone-ocr-", ".png");
                    try {
                        ImageIO.write(image, "png", tempImg.toFile());
                        OcrResult result = ocrEngine.runOcr(tempImg.toAbsolutePath().toString());
                        text = result.getStrRes() != null ? result.getStrRes().trim() : "";
                        mode = "RAPID_OCR";
                    } finally {
                        Files.deleteIfExists(tempImg);
                    }
                }

                if (!text.isBlank()) {
                    finalDocs.add(new Document(
                            text,
                            Map.of(
                                    "source_file", fileName,
                                    "page_number", i + 1,
                                    "extraction_mode", mode
                            )
                    ));
                }
            }
        }
        return finalDocs;
    }
}