package com.demo.interview.document.service;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.common.type.DocumentParseStatus;
import com.demo.interview.document.parse.ExtractedDocument;
import com.demo.interview.document.parse.TikaDocumentParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * DocumentParseService 内存解析上传文件：类型白名单、大小上限、字符截断、可恢复失败。
 */
@Service
public class DocumentParseService {

    private static final Logger log = LoggerFactory.getLogger(DocumentParseService.class);

    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("pdf", "doc", "docx", "txt", "md", "markdown", "html", "htm");
    private static final Map<String, String> EXTENSION_MIME = Map.of(
            "pdf", "application/pdf",
            "doc", "application/msword",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "txt", "text/plain",
            "md", "text/markdown",
            "markdown", "text/markdown",
            "html", "text/html",
            "htm", "text/html");

    private final TikaDocumentParser parser;
    private final InterviewProperties properties;

    public DocumentParseService(TikaDocumentParser parser, InterviewProperties properties) {
        this.parser = parser;
        this.properties = properties;
    }

    /**
     * 解析上传文件。
     *
     * @param file multipart 文件
     * @return 解析结果
     */
    public ParseResult parse(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "file is required");
        }
        long maxBytes = properties.document().maxBytes();
        if (file.getSize() > maxBytes) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE, "File exceeds the configured maximum size");
        }
        String filename = file.getOriginalFilename();
        String extension = extensionOf(filename);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE, "Unsupported file type: " + extension);
        }

        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException ex) {
            throw new ApiException(ErrorCode.DOCUMENT_PARSE_FAILED, "Failed to read the uploaded file", ex);
        }
        if (data.length > maxBytes) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE, "File exceeds the configured maximum size");
        }

        try {
            ExtractedDocument extracted = parser.parse(data, filename);
            String text = extracted.text() == null ? "" : extracted.text().trim();
            boolean truncated = false;
            int maxChars = properties.document().maxChars();
            if (text.length() > maxChars) {
                text = text.substring(0, maxChars);
                truncated = true;
            }
            if (text.isBlank()) {
                return ParseResult.failed(extractionMime(extension, extracted),
                        "No readable text could be extracted from this file");
            }
            log.info("Document parsed, chars={}, mime={}", text.length(), extractionMime(extension, extracted));
            return new ParseResult(DocumentParseStatus.SUCCESS, text, text.length(), truncated,
                    extractionMime(extension, extracted), null);
        } catch (Exception ex) {
            log.warn("Document parse failed, extension={}, size={}", extension, data.length);
            return ParseResult.failed(extensionMime(extension), "The document could not be parsed; "
                    + "please try another file or paste the text directly");
        }
    }

    private static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int index = filename.lastIndexOf('.');
        if (index < 0 || index == filename.length() - 1) {
            return "";
        }
        return filename.substring(index + 1).toLowerCase(Locale.ROOT);
    }

    private static String extractionMime(String extension, ExtractedDocument extracted) {
        if (extracted != null && extracted.mimeType() != null && !extracted.mimeType().isBlank()
                && !"application/octet-stream".equals(extracted.mimeType())) {
            return extracted.mimeType();
        }
        return extensionMime(extension);
    }

    private static String extensionMime(String extension) {
        return EXTENSION_MIME.getOrDefault(extension, "application/octet-stream");
    }

    /**
     * 解析结果，对应合同 5.2 响应体。
     *
     * @param parseStatus 解析状态
     * @param text        提取文本
     * @param charCount   字符数
     * @param truncated   是否截断
     * @param mimeType    MIME
     * @param message     可读信息
     */
    public record ParseResult(DocumentParseStatus parseStatus, String text, int charCount,
                              boolean truncated, String mimeType, String message) {

        /**
         * 可恢复失败结果。
         *
         * @param mimeType MIME
         * @param message  可读信息
         * @return 失败结果
         */
        public static ParseResult failed(String mimeType, String message) {
            return new ParseResult(DocumentParseStatus.FAILED, "", 0, false, mimeType, message);
        }
    }
}
