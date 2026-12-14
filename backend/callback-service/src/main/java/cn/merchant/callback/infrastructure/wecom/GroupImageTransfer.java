package cn.merchant.callback.infrastructure.wecom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Convert the group QR into a welcome-message image once, when configuring the industry. */
final class GroupImageTransfer {
    private static final String UPLOAD = "https://qyapi.weixin.qq.com/cgi-bin/media/uploadimg?access_token=";
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final Duration TIMEOUT = Duration.ofSeconds(7);
    private final WecomClient.Exchange http;
    private final ObjectMapper json;

    GroupImageTransfer(WecomClient.Exchange http, ObjectMapper json) {
        this.http = http;
        this.json = json;
    }

    String upload(String validatedQrUrl, String token) {
        if (token == null || token.isBlank()) throw new IllegalStateException("GROUP_IMAGE_TOKEN_MISSING");
        // Never attach the application token to the CDN request.
        URI source = official(validatedQrUrl, false);
        HttpResponse<byte[]> image = send(HttpRequest.newBuilder(source).timeout(TIMEOUT)
                .header("Accept", "image/png, image/jpeg").GET().build());
        String type = imageType(image);
        String extension = "image/png".equals(type) ? "png" : "jpg";
        String boundary = "WeCom-" + UUID.randomUUID();
        String header = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"media\"; filename=\"group."
                + extension + "\"\r\nContent-Type: " + type + "\r\nContent-Length: " + image.body().length + "\r\n\r\n";
        var multipart = BodyPublishers.concat(BodyPublishers.ofString(header), BodyPublishers.ofByteArray(image.body()),
                BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(UPLOAD + URLEncoder.encode(token, StandardCharsets.UTF_8)))
                .timeout(TIMEOUT).header("Accept", "application/json")
                .header("Content-Type", "multipart/form-data; boundary=" + boundary).POST(multipart).build();
        JsonNode data;
        try {
            data = json.readTree(send(request).body());
        } catch (IOException invalid) {
            throw new IllegalStateException("GROUP_IMAGE_UPLOAD_INVALID");
        }
        if (data == null || !data.path("errcode").isIntegralNumber() || !data.path("errcode").canConvertToInt()) {
            throw new IllegalStateException("GROUP_IMAGE_UPLOAD_INVALID");
        }
        int code = data.get("errcode").intValue();
        if (code != 0) throw new IllegalStateException("WECOM_API_" + code);
        return official(data.path("url").textValue(), true).toString();
    }

    private static URI official(String value, boolean uploaded) {
        if (value != null && value.length() <= (uploaded ? 1600 : 4096)) {
            try {
                URI uri = URI.create(value);
                String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                boolean cdn = host.endsWith(".qpic.cn") || host.equals("wwcdn.weixin.qq.com");
                boolean https = "https".equalsIgnoreCase(uri.getScheme());
                // The API may return an older http uploadimg URL. Only emit HTTPS.
                if (cdn && (https || uploaded && "http".equalsIgnoreCase(uri.getScheme())) &&
                        uri.getRawUserInfo() == null && uri.getPort() == -1 && uri.getRawFragment() == null &&
                        uri.getRawPath().length() > 1) {
                    return URI.create("https" + value.substring(value.indexOf(':')));
                }
            } catch (IllegalArgumentException ignored) {
                // Do not propagate URI diagnostics, which contain the raw URL.
            }
        }
        throw new IllegalStateException("GROUP_IMAGE_URL_INVALID");
    }

    private static String imageType(HttpResponse<byte[]> response) {
        byte[] bytes = response.body();
        String declared = response.headers().firstValue("Content-Type").orElse("application/octet-stream")
                .split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (bytes.length < 5 || !readers.hasNext()) throw new IOException();
            var reader = readers.next();
            try {
                String type = "image/" + reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!type.equals("image/png") && !type.equals("image/jpeg")) throw new IOException();
                if (!declared.equals("application/octet-stream") && !declared.equals(type)) throw new IOException();
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                // Bound decoded memory independently of the compressed download size.
                if (width <= 0 || height <= 0 || width > 4096 || height > 4096 ||
                        (long) width * height > 4_194_304L) throw new IOException();
                reader.read(0);
                return type;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException invalid) {
            throw new IllegalStateException("GROUP_IMAGE_CONTENT_INVALID");
        }
    }

    private HttpResponse<byte[]> send(HttpRequest request) {
        CompletableFuture<HttpResponse<byte[]>> future = null;
        try {
            // The supplied client uses Redirect.NEVER. Reject redirect history in substitute transports too.
            future = http.send(request, info -> new WecomClient.LimitedBody());
            HttpResponse<byte[]> response = future.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() == 200 && response.previousResponse().isEmpty() &&
                    request.uri().equals(response.uri()) && response.body() != null && response.body().length <= MAX_BYTES) {
                return response;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            if (future != null) future.cancel(true);
        } catch (TimeoutException timeout) {
            if (future != null) future.cancel(true);
        } catch (ExecutionException | RuntimeException ignored) {
            // Network failures may contain the request token. Do not retry or retain a raw cause.
        }
        throw new IllegalStateException("GROUP_IMAGE_TRANSFER_FAILED");
    }
}
