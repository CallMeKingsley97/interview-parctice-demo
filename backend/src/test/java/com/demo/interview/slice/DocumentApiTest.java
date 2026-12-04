package com.demo.interview.slice;

import com.demo.interview.support.HttpTestClient;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文档解析接口 5.2：TXT 成功、不支持类型 400、空文件 400、文本截断与字符数。
 */
class DocumentApiTest extends IntegrationTestBase {

    private HttpTestClient http() {
        return new HttpTestClient(port);
    }

    @Test
    void parsesPlainTextFile() {
        byte[] content = ("Senior Data Engineer\nSkills\nAzure, Python, SQL\n").getBytes();
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/documents/parse", "file", "resume.txt", content, java.util.Map.of());

        assertThat(response.status()).isEqualTo(200);
        JsonNode body = response.json();
        assertThat(body.path("parseStatus").asText()).isEqualTo("SUCCESS");
        assertThat(body.path("text").asText()).contains("Azure, Python, SQL");
        assertThat(body.path("charCount").asInt()).isGreaterThan(0);
        assertThat(body.path("truncated").asBoolean()).isFalse();
    }

    @Test
    void rejectsUnsupportedExtension() {
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/documents/parse", "file", "payload.exe",
                new byte[]{1, 2, 3}, java.util.Map.of());

        assertThat(response.status()).isEqualTo(400);
        JsonNode error = response.json().path("error");
        assertThat(error.path("code").asText()).isEqualTo("UNSUPPORTED_FILE_TYPE");
        assertThat(response.header("X-Request-Id")).startsWith("req_");
        assertThat(response.json().path("requestId").asText()).isEqualTo(response.header("X-Request-Id"));
    }

    @Test
    void rejectsEmptyFile() {
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/documents/parse", "file", "empty.txt", new byte[0], java.util.Map.of());

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().path("error").path("code").asText()).isEqualTo("INVALID_ARGUMENT");
    }

    @Test
    void unreadableFileReturnsRecoverableFailedStatus() {
        // 扩展名合法但内容不是可解析文本：返回 200 + FAILED（可恢复）。
        HttpTestClient.Response response = http().postMultipart(
                "/api/v1/interview/documents/parse", "file", "broken.pdf",
                new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D, 0x00, 0x01, 0x02}, java.util.Map.of());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().path("parseStatus").asText()).isEqualTo("FAILED");
        assertThat(response.json().path("message").asText()).isNotBlank();
    }
}
