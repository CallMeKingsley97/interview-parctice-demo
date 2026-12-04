package com.demo.interview.document.parse;

import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

/**
 * TikaDocumentParser 仅在内存解析上传文件，不落盘。
 */
@Component
public class TikaDocumentParser {

    /**
     * 解析文件字节。
     *
     * @param data     文件字节
     * @param filename 原始文件名（用于扩展名提示）
     * @return 解析结果
     * @throws Exception 可恢复解析异常
     */
    public ExtractedDocument parse(byte[] data, String filename) throws Exception {
        AutoDetectParser parser = new AutoDetectParser();
        Metadata metadata = new Metadata();
        if (filename != null && !filename.isBlank()) {
            metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, filename);
        }
        try (InputStream input = new ByteArrayInputStream(data)) {
            BodyContentHandler handler = new BodyContentHandler(-1);
            parser.parse(input, handler, metadata, new ParseContext());
            String text = handler.toString();
            String mimeType = metadata.get(Metadata.CONTENT_TYPE);
            return new ExtractedDocument(text, false, mimeType);
        }
    }
}
