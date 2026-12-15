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
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.Ordered;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate jdbcTemplate;
    private final ChatClient unifiedChatClient;

    public HospitalCapstoneService(
            ChatClient.Builder chatClientBuilder,
            VectorStore vectorStore,
            JdbcTemplate jdbcTemplate,
            HospitalCapstoneTools hospitalCapstoneTools,
            ToolCallbackProvider mcpToolCallbackProvider
    ) {
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;

        ChatMemory chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(20)
                .build();

        QuestionAnswerAdvisor ragAdvisor = QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(SearchRequest.builder()
                        .topK(4)
                        .similarityThreshold(0.15)
                        .build())
                .order(Ordered.HIGHEST_PRECEDENCE + 30)
                .build();

        this.unifiedChatClient = chatClientBuilder.clone()
                .defaultSystem(
                        "You are a Unified Hospital Front-Desk & Clinical Operations Assistant.\n\n" +
                                "STRICT RULES:\n" +
                                "1. HOSPITAL DOCUMENT & PRESCRIPTION QUESTIONS: Read the retrieved RAG context carefully and extract " +
                                "available details (hospital/clinic name, doctor name, patient name, diagnosis, medicines). " +
                                "If some requested fields are missing, provide the available details and list what is missing.\n" +
                                "2. NON-HOSPITAL DOCUMENTS (e.g., Resumes, Invoices, General PDFs): If the retrieved document context does NOT contain " +
                                "hospital, medical, or prescription information, DO NOT call any MCP filesystem or database tools. " +
                                "Instead, reply in 2 to 3 concise lines stating that the uploaded document does not provide hospital or prescription information, " +
                                "and briefly summarize what information the document actually contains.\n" +
                                "3. LIVE HOSPITAL OPERATIONS (@Tool): Use findDoctorsByDepartment, bookProvisionalAppointment, checkAppointmentStatus, " +
                                "and requestAppointmentCancellation (always share the APR-XXXXXX supervisor approval ticket ID).\n" +
                                "4. EXTERNAL MCP SERVERS: Use MCP tools ONLY when the user explicitly asks to inspect MCP report files or query PostgreSQL tables."
                )
                .defaultAdvisors(
                        new CapstoneGuardrailAdvisor(),
                        new SimpleLoggerAdvisor(Ordered.HIGHEST_PRECEDENCE + 10),
                        MessageChatMemoryAdvisor.builder(chatMemory)
                                .order(Ordered.HIGHEST_PRECEDENCE + 20)
                                .build(),
                        ragAdvisor
                )
                .defaultTools(hospitalCapstoneTools, mcpToolCallbackProvider)
                .defaultOptions(ChatOptions.builder()
                        .temperature(0.0))
                .build();
    }

    public List<String> listUploadedDocuments() {
        try {
            return jdbcTemplate.queryForList(
                    "SELECT DISTINCT metadata->>'source_file' AS file_name " +
                            "FROM vector_store " +
                            "WHERE metadata->>'source_file' IS NOT NULL " +
                            "ORDER BY file_name",
                    String.class
            );
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * Delete all embedded chunks for a specific uploaded PDF from PostgreSQL pgvector
     */
    public int deleteDocument(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("fileName is required to delete a document.");
        }
        return jdbcTemplate.update(
                "DELETE FROM vector_store WHERE metadata->>'source_file' = ?",
                fileName
        );
    }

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
                .withMinChunkSizeChars(50)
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

        try (PDDocument pdDocument = Loader.loadPDF(pdfBytes)) {
            PDFRenderer renderer = new PDFRenderer(pdDocument);
            int totalPages = pdDocument.getNumberOfPages();

            for (int i = 0; i < totalPages; i++) {
                String text = (i < rawPages.size() && rawPages.get(i).getText() != null)
                        ? rawPages.get(i).getText().trim()
                        : "";
                String mode = "PDF_TEXT";

                if (text.length() < MIN_TEXT_CHARS_PER_PAGE) {
                    BufferedImage image = renderer.renderImageWithDPI(i, 150, ImageType.RGB);
                    Path tempImg = Files.createTempFile("capstone-ocr-", ".png");
                    try {
                        ImageIO.write(image, "png", tempImg.toFile());
                        byte[] pngBytes = Files.readAllBytes(tempImg);

                        String visionText = this.unifiedChatClient.prompt()
                                .user(u -> u
                                        .text("Transcribe all printed and handwritten text from this medical document image accurately. Output only the extracted text.")
                                        .media(org.springframework.util.MimeTypeUtils.IMAGE_PNG, new ByteArrayResource(pngBytes))
                                )
                                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, "ocr-system"))
                                .call()
                                .content();

                        text = visionText != null ? visionText.trim() : "";
                        mode = "VISION_OCR";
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