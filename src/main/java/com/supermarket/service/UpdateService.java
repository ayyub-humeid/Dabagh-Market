package com.supermarket.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Looks for a newer setup on the releases page and downloads it. Nothing is sent from the shop. */
public class UpdateService {

    // Kept apart from the code repository, so the code can become private without breaking updates.
    private static final String REPOSITORY = "ayyub-humeid/Dabagh-Market-releases";

    private static final Pattern TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"v?(\\d+(?:\\.\\d+){0,2})\"");
    private static final Pattern NOTES = Pattern.compile("\"body\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern SETUP = Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.exe)\"");
    private static final Pattern DIGEST = Pattern.compile("\"digest\"\\s*:\\s*\"sha256:([0-9a-fA-F]{64})\"");

    /** A published version. sha256 is null when the releases page gives none. */
    public record Release(String version, String notes, URI setup, String sha256) {
    }

    private final URI latest;
    private final String downloadPrefix;

    public UpdateService() {
        this("https://api.github.com/repos/" + REPOSITORY + "/releases/latest",
                "https://github.com/" + REPOSITORY + "/releases/download/");
    }

    public UpdateService(String latestUrl, String downloadPrefix) {
        this.latest = URI.create(latestUrl);
        this.downloadPrefix = downloadPrefix;
    }

    public static String currentVersion() {
        try (InputStream in = UpdateService.class.getResourceAsStream("/version.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The newest release, or empty when this program is up to date or nothing is published yet. */
    public Optional<Release> check() {
        try (HttpClient client = client()) {
            HttpResponse<String> response = client.send(request(latest, Duration.ofSeconds(20)),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 404) {
                return Optional.empty();
            }
            if (response.statusCode() != 200) {
                throw new BusinessException("تعذر التحقق الآن. حاول بعد قليل.");
            }
            String json = response.body();
            Matcher tag = TAG.matcher(json);
            if (!tag.find() || !newer(tag.group(1), currentVersion())) {
                return Optional.empty();
            }
            Matcher setup = SETUP.matcher(json);
            if (!setup.find() || !setup.group(1).startsWith(downloadPrefix)) {
                throw new BusinessException("الإصدار " + tag.group(1) + " منشور بدون ملف التثبيت.");
            }
            Matcher notes = NOTES.matcher(json);
            Matcher digest = DIGEST.matcher(json);
            return Optional.of(new Release(tag.group(1), notes.find() ? unescape(notes.group(1)) : "",
                    URI.create(setup.group(1)), digest.find() ? digest.group(1) : null));
        } catch (IOException e) {
            throw new BusinessException("تعذر الاتصال. تأكد من الإنترنت.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("أُلغي التحقق.");
        }
    }

    /** Saves the setup in a new temporary folder. A damaged download is refused. */
    public Path download(Release release) {
        try (HttpClient client = client()) {
            Path file = Files.createTempDirectory("dabagh-update").resolve("setup-" + release.version() + ".exe");
            HttpResponse<Path> response = client.send(request(release.setup(), Duration.ofMinutes(10)),
                    HttpResponse.BodyHandlers.ofFile(file));
            if (response.statusCode() != 200) {
                throw new BusinessException("تعذر تنزيل التحديث. حاول بعد قليل.");
            }
            if (release.sha256() != null && !release.sha256().equalsIgnoreCase(sha256(file))) {
                Files.delete(file);
                throw new BusinessException("الملف الذي نزل تالف. حاول من جديد.");
            }
            return file;
        } catch (IOException e) {
            throw new BusinessException("انقطع التنزيل. تأكد من الإنترنت وحاول من جديد.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("أُلغي التنزيل.");
        }
    }

    public static boolean newer(String candidate, String current) {
        String[] a = candidate.split("\\.");
        String[] b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int difference = Integer.compare(i < a.length ? Integer.parseInt(a[i]) : 0,
                    i < b.length ? Integer.parseInt(b[i]) : 0);
            if (difference != 0) {
                return difference > 0;
            }
        }
        return false;
    }

    private static HttpClient client() {
        return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(15)).build();
    }

    private static HttpRequest request(URI uri, Duration timeout) {
        return HttpRequest.newBuilder(uri).timeout(timeout).header("User-Agent", "supermarket-pos").build();
    }

    private static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String unescape(String json) {
        Matcher escape = Pattern.compile("\\\\(u[0-9a-fA-F]{4}|.)").matcher(json);
        return escape.replaceAll(found -> {
            String code = found.group(1);
            String text = switch (code.charAt(0)) {
                case 'n' -> "\n";
                case 'r' -> "";
                case 't' -> " ";
                case 'u' -> code.length() == 5 ? String.valueOf((char) Integer.parseInt(code.substring(1), 16)) : code;
                default -> code;
            };
            return Matcher.quoteReplacement(text);
        });
    }
}
