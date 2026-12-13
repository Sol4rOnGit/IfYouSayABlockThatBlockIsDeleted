package me.hiresh.ifyousayablockthatblockisdeleted.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class VoskSTT {
    private static final float SAMPLE_RATE = 16000.0f;
    private static final String MODEL_NAME = "vosk-model-en-us-0.22-lgraph";
    private static final String MODEL_URL = "https://alphacephei.com/vosk/models/" + MODEL_NAME + ".zip";
    private static final Pattern TEXT_JSON_PATTERN = Pattern.compile("\"text\"\\s*:\\s*\"([^\"]*)\"");
    private static final long NO_MODEL_NOTICE_COOLDOWN_MS = 10_000L;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "IfYouSayABlock-Vosk-Worker");
        thread.setDaemon(true);
        return thread;
    });

    private final Consumer<String> onTranscript;
    private final AtomicLong lastNoModelNoticeMs = new AtomicLong(0L);
    private volatile Model model;

    public VoskSTT(Consumer<String> onTranscript) {
        this.onTranscript = onTranscript;
        executor.submit(this::initModelAsync);
    }

    private void initModelAsync() {
        LibVosk.setLogLevel(LogLevel.WARNINGS);

        Path baseDir = FabricLoader.getInstance()
                .getConfigDir()
                .resolve("ifyousayablockthatblockisdeleted");

        try {
            Files.createDirectories(baseDir);
            Path modelPath = resolveModelPath(baseDir);

            if (modelPath == null) {
                notifyStatus(
                        "No model loaded yet — downloading " + MODEL_NAME + " (probably your first time).",
                        ChatFormatting.YELLOW
                );
                downloadAndExtractModel(baseDir);
                notifyStatus("Done downloading!", ChatFormatting.GREEN);
                modelPath = resolveModelPath(baseDir);
            }

            if (modelPath == null) {
                notifyStatus("No model loaded — failed to prepare " + MODEL_NAME + ".", ChatFormatting.RED);
                return;
            }

            this.model = new Model(modelPath.toAbsolutePath().toString());
            notifyStatus("Vosk ready! Model loaded.", ChatFormatting.GREEN);
        } catch (Exception e) {
            notifyStatus("No model loaded — Vosk setup failed: " + e.getMessage(), ChatFormatting.RED);
            e.printStackTrace();
        }
    }

    private void downloadAndExtractModel(Path baseDir) throws IOException, InterruptedException {
        Path tempZip = baseDir.resolve(MODEL_NAME + ".zip.tmp");

        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .build();

        HttpRequest request = HttpRequest.newBuilder(URI.create(MODEL_URL)).GET().build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());

        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " downloading " + MODEL_URL);
        }

        try (InputStream in = response.body()) {
            Files.copy(in, tempZip, StandardCopyOption.REPLACE_EXISTING);
        }

        System.out.println("[IfYouSayABlock] Extracting Vosk model...");
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(tempZip))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                Path target = baseDir.resolve(entry.getName()).normalize();
                if (!target.startsWith(baseDir)) {
                    throw new IOException("Blocked unsafe zip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(zis, target, StandardCopyOption.REPLACE_EXISTING);
                }
                zis.closeEntry();
            }
        } finally {
            Files.deleteIfExists(tempZip);
        }
    }

    private Path resolveModelPath(Path baseDir) {
        Path direct = baseDir.resolve(MODEL_NAME);
        if (Files.isDirectory(direct.resolve("am")) || Files.isDirectory(direct.resolve("conf"))) {
            return direct;
        }
        Path nested = direct.resolve(MODEL_NAME);
        if (Files.isDirectory(nested.resolve("am")) || Files.isDirectory(nested.resolve("conf"))) {
            return nested;
        }
        return null;
    }

    public void transcribeAsync(byte[] pcm16kMonoBytes) {
        Model activeModel = this.model;
        if (activeModel == null) {
            long now = System.currentTimeMillis();
            long prev = lastNoModelNoticeMs.get();
            if (now - prev >= NO_MODEL_NOTICE_COOLDOWN_MS && lastNoModelNoticeMs.compareAndSet(prev, now)) {
                notifyStatus(
                        "No model loaded yet — if it's your first time, it is probably still downloading.",
                        ChatFormatting.GOLD
                );
            }
            return;
        }

        if (pcm16kMonoBytes == null || pcm16kMonoBytes.length == 0) {
            return;
        }

        executor.submit(() -> {
            try (Recognizer recognizer = new Recognizer(activeModel, SAMPLE_RATE)) {
                int chunkSize = 4096;
                for (int offset = 0; offset < pcm16kMonoBytes.length; offset += chunkSize) {
                    int length = Math.min(chunkSize, pcm16kMonoBytes.length - offset);
                    byte[] chunk = new byte[length];
                    System.arraycopy(pcm16kMonoBytes, offset, chunk, 0, length);
                    recognizer.acceptWaveForm(chunk, length);
                }

                String finalJson = recognizer.getFinalResult();
                String transcript = extractText(finalJson).trim().toLowerCase();
                if (!transcript.isEmpty() && !transcript.equals("[unk]")) {
                    onTranscript.accept(transcript);
                }
            } catch (Exception e) {
                System.err.println("[IfYouSayABlock] Vosk transcription error: " + e.getMessage());
                e.printStackTrace();
            }
        });
    }

    private void notifyStatus(String text, ChatFormatting color) {
        System.out.println("[IfYouSayABlock] " + text);
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (client.player != null) {
                Component msg = Component.literal("[IfYouSayABlock] ")
                        .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                        .append(Component.literal(text).withStyle(color));
                client.player.displayClientMessage(msg, false);
            }
        });
    }

    private String extractText(String voskJson) {
        if (voskJson == null || voskJson.isEmpty()) {
            return "";
        }
        Matcher matcher = TEXT_JSON_PATTERN.matcher(voskJson);
        return matcher.find() ? matcher.group(1) : "";
    }

    public void shutdown() {
        executor.shutdownNow();
        if (model != null) {
            model.close();
            model = null;
        }
    }
}