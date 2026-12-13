package me.hiresh.ifyousayablockthatblockisdeleted.client;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

public class MicBuffer {

    private static final double START_THRESHOLD = 450.0;
    private static final double KEEP_ALIVE_THRESHOLD = 250.0;
    private static final long SILENCE_TIMEOUT_MS = 450;
    private static final long MIN_CLIP_MS = 250;
    private static final int PRE_ROLL_FRAMES = 15; // ~300ms at 20ms per SVC frame

    private final ByteArrayOutputStream pcm16kBuffer = new ByteArrayOutputStream();
    private final Deque<byte[]> preRoll = new ArrayDeque<>(PRE_ROLL_FRAMES);
    private final Consumer<byte[]> onClipReady;

    private boolean recording = false;
    private long clipStartMs = 0;
    private long lastLoudMs = 0;

    public MicBuffer(Consumer<byte[]> onClipReady) {
        this.onClipReady = onClipReady;
    }

    public synchronized void addSamples(short[] samples, int downsampleStep) {
        if (samples == null || samples.length == 0) {
            return;
        }

        long now = System.currentTimeMillis();
        double rms = calculateRms(samples);
        byte[] frameBytes = downsampleWithBoxFilter(samples, downsampleStep);

        if (!recording) {
            if (preRoll.size() >= PRE_ROLL_FRAMES) {
                preRoll.removeFirst();
            }
            preRoll.addLast(frameBytes);

            if (rms >= START_THRESHOLD) {
                recording = true;
                clipStartMs = now - (preRoll.size() * 20L);
                lastLoudMs = now;
                pcm16kBuffer.reset();
                for (byte[] buffered : preRoll) {
                    pcm16kBuffer.write(buffered, 0, buffered.length);
                }
                preRoll.clear();
            }
        } else {
            // Write ALL audio while recording so consonants/quiet syllables aren't clipped
            pcm16kBuffer.write(frameBytes, 0, frameBytes.length);

            if (rms >= KEEP_ALIVE_THRESHOLD) {
                lastLoudMs = now;
            } else if ((now - lastLoudMs) >= SILENCE_TIMEOUT_MS) {
                flushIfValid(now);
            }
        }
    }

    public synchronized void tick() {
        long now = System.currentTimeMillis();
        if (recording && (now - lastLoudMs) >= SILENCE_TIMEOUT_MS) {
            flushIfValid(now);
        }
    }

    private void flushIfValid(long now) {
        long durationMs = now - clipStartMs;
        byte[] audioBytes = pcm16kBuffer.toByteArray();
        pcm16kBuffer.reset();
        recording = false;

        if (durationMs >= MIN_CLIP_MS && audioBytes.length > 0) {
            onClipReady.accept(audioBytes);
        }
    }

    private byte[] downsampleWithBoxFilter(short[] samples, int step) {
        int safeStep = Math.max(1, step);
        int outCount = samples.length / safeStep;
        ByteBuffer out = ByteBuffer.allocate(outCount * 2).order(ByteOrder.LITTLE_ENDIAN);

        for (int i = 0; i + safeStep <= samples.length; i += safeStep) {
            int sum = 0;
            for (int j = 0; j < safeStep; j++) {
                sum += samples[i + j];
            }
            out.putShort((short) (sum / safeStep));
        }
        return out.array();
    }

    private double calculateRms(short[] samples) {
        double sumSquares = 0.0;
        for (short s : samples) {
            sumSquares += (double) s * (double) s;
        }
        return Math.sqrt(sumSquares / samples.length);
    }
}