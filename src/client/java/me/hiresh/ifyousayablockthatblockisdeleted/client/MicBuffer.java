package me.hiresh.ifyousayablockthatblockisdeleted.client;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Consumer;

public class MicBuffer {

    private static final double AMPLITUDE_THRESHOLD = 900.0;

    private static final long SILENCE_TIMEOUT_MS = 300;

    private static final long MIN_CLIP_MS = 250;

    private final ByteArrayOutputStream pcm16kBuffer = new ByteArrayOutputStream();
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

        if (rms >= AMPLITUDE_THRESHOLD) {
            if (!recording) {
                recording = true;
                clipStartMs = now;
                pcm16kBuffer.reset();
            }
            lastLoudMs = now;
            appendDownsampledBytes(samples, downsampleStep);
        } else if (recording && (now - lastLoudMs) >= SILENCE_TIMEOUT_MS) {
            flushIfValid(now);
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

    private void appendDownsampledBytes(short[] samples, int step) {
        int safeStep = Math.max(1, step);
        int outCount = (samples.length + safeStep - 1) / safeStep;
        ByteBuffer out = ByteBuffer.allocate(outCount * 2).order(ByteOrder.LITTLE_ENDIAN);

        for (int i = 0; i < samples.length; i += safeStep) {
            out.putShort(samples[i]);
        }
        pcm16kBuffer.write(out.array(), 0, out.position());
    }

    private double calculateRms(short[] samples) {
        double sumSquares = 0.0;
        for (short s : samples) {
            sumSquares += (double) s * (double) s;
        }
        return Math.sqrt(sumSquares / samples.length);
    }
}
