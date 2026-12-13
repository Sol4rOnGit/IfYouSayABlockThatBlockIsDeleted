package me.hiresh.ifyousayablockthatblockisdeleted.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class VoskSTT {
    private static final float SAMPLE_RATE = 16000.0f;
    private static final String MODEL_NAME = "vosk-model-small-en-us-0.15";
    private static final String MODEL_URL = "https://alphacephei.com/vosk/models/" + MODEL_NAME + ".zip";
    private static final Pattern TEXT_JSON_PATTERN = Pattern.compile("\"text\"\\s*:\\s*\"([^\"]*)\"");

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "IfYouSayABlock-Vosk-Worker");
        thread.setDaemon(true);
        return thread;
    });

    private final Consumer<String> onTranscript;
    private volatile Model model;
    private volatile String blockGrammarJson;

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
                System.out.println("[IfYouSayABlock] Vosk model missing. Downloading " + MODEL_NAME + " (~40MB)...");
                downloadAndExtractModel(baseDir);
                modelPath = resolveModelPath(baseDir);
            }

            if (modelPath == null) {
                System.err.println("[IfYouSayABlock] Failed to prepare Vosk model in " + baseDir);
                return;
            }

            this.blockGrammarJson = buildBlockGrammarJson();
            this.model = new Model(modelPath.toAbsolutePath().toString());
            System.out.println("[IfYouSayABlock] Vosk ready! Model loaded from: " + modelPath.toAbsolutePath());
        } catch (Exception e) {
            System.err.println("[IfYouSayABlock] Vosk setup failed: " + e.getMessage());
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

    private String buildBlockGrammarJson() {
        Set<String> phrases = new LinkedHashSet<>();
        for (Identifier id : BuiltInRegistries.BLOCK.keySet()) {
            String path = id.getPath(); // e.g., "oak_planks", "diamond_ore", "stone"
            if (path.equals("air") || path.equals("cave_air") || path.equals("void_air")) {
                continue;
            }
            String spoken = path.replace('_', ' ');
            phrases.add(spoken);
            for (String word : spoken.split(" ")) {
                if (word.length() > 1) {
                    phrases.add(word);
                }
            }
        }
        phrases.add("[unk]");

        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String phrase : phrases) {
            if (!first) sb.append(',');
            sb.append('"').append(phrase).append('"');
            first = false;
        }
        sb.append(']');
        return sb.toString();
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
        if (activeModel == null || pcm16kMonoBytes == null || pcm16kMonoBytes.length == 0) {
            return;
        }

        executor.submit(() -> {
            try (Recognizer recognizer = (blockGrammarJson != null)
                    ? new Recognizer(activeModel, SAMPLE_RATE, blockGrammarJson)
                    : new Recognizer(activeModel, SAMPLE_RATE)) {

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