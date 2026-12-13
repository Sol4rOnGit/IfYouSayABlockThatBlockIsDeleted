package me.hiresh.ifyousayablockthatblockisdeleted.client;

import net.fabricmc.loader.api.FabricLoader;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VoskSTT {
    private static final float SAMPLE_RATE = 16000.0f;
    private static final Pattern TEXT_JSON_PATTERN = Pattern.compile("\"text\"\\s*:\\s*\"([^\"]*)\"");

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "IfYouSayABlock-Vosk-Worker");
        thread.setDaemon(true);
        return thread;
    });

    private final Consumer<String> onTranscript;
    private Model model;

    public VoskSTT(Consumer<String> onTranscript) {
        this.onTranscript = onTranscript;
        initModel();
    }

    private void initModel() {
        LibVosk.setLogLevel(LogLevel.WARNINGS);

        Path baseDir = FabricLoader.getInstance()
                .getConfigDir()
                .resolve("ifyousayablockthatblockisdeleted");

        Path modelPath = resolveModelPath(baseDir);
        if (modelPath == null) {
            System.err.println("[IfYouSayABlock] Vosk model not found under: " + baseDir.toAbsolutePath());
            System.err.println("[IfYouSayABlock] Extract vosk-model-small-en-us-0.15 into that folder.");
            return;
        }

        try {
            this.model = new Model(modelPath.toAbsolutePath().toString());
            System.out.println("[IfYouSayABlock] Loaded Vosk model from: " + modelPath.toAbsolutePath());
        } catch (IOException e) {
            System.err.println("[IfYouSayABlock] Failed to load Vosk model from " + modelPath + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private Path resolveModelPath(Path baseDir) {
        Path direct = baseDir.resolve("vosk-model-small-en-us-0.15");
        if (Files.isDirectory(direct.resolve("am")) || Files.isDirectory(direct.resolve("conf"))) {
            return direct;
        }

        // Handle accidental double-nesting like .../vosk-model-small-en-us-0.15/vosk-model-small-en-us-0.15
        Path nested = direct.resolve("vosk-model-small-en-us-0.15");
        if (Files.isDirectory(nested.resolve("am")) || Files.isDirectory(nested.resolve("conf"))) {
            return nested;
        }

        if (Files.isDirectory(baseDir.resolve("am")) || Files.isDirectory(baseDir.resolve("conf"))) {
            return baseDir;
        }

        return null;
    }

    public void transcribeAsync(byte[] pcm16kMonoBytes) {
        if (model == null || pcm16kMonoBytes == null || pcm16kMonoBytes.length == 0) {
            return;
        }

        executor.submit(() -> {
            try (Recognizer recognizer = new Recognizer(model, SAMPLE_RATE)) {
                int chunkSize = 4096;
                for (int offset = 0; offset < pcm16kMonoBytes.length; offset += chunkSize) {
                    int length = Math.min(chunkSize, pcm16kMonoBytes.length - offset);
                    byte[] chunk = new byte[length];
                    System.arraycopy(pcm16kMonoBytes, offset, chunk, 0, length);
                    recognizer.acceptWaveForm(chunk, length);
                }

                String finalJson = recognizer.getFinalResult();
                String transcript = extractText(finalJson).trim().toLowerCase();
                if (!transcript.isEmpty()) {
                    onTranscript.accept(transcript);
                }
            } catch (Exception e) {
                System.err.println("[IfYouSayABlock] Vosk transcription error: " + e.getMessage());
                e.printStackTrace();
            }
        });
    }

    private String extractText(String voskJson) {
        if (voskJson == null || voskJson.isEmpty()) {
            return "";
        }
        Matcher matcher = TEXT_JSON_PATTERN.matcher(voskJson);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return "";
    }

    public void shutdown() {
        executor.shutdownNow();
        if (model != null) {
            model.close();
            model = null;
        }
    }
}
