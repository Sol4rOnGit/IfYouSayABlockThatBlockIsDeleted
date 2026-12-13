package me.hiresh.ifyousayablockthatblockisdeleted.client;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import me.hiresh.ifyousayablockthatblockisdeleted.DeleteBlocksPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

import java.util.List;

public class VoiceChatImplementation implements VoicechatPlugin {

    private static final BlockSpeechMatcher BLOCK_MATCHER = new BlockSpeechMatcher();

    public static final VoskSTT VOSK_STT = new VoskSTT(spokenText -> {
        System.out.println("[Vosk STT] Heard: " + spokenText);
        List<String> matchedBlocks = BLOCK_MATCHER.matchBlockPaths(spokenText);
        if (!matchedBlocks.isEmpty()) {
            Minecraft.getInstance().execute(() -> {
                if (Minecraft.getInstance().getConnection() != null) {
                    ClientPlayNetworking.send(new DeleteBlocksPayload(matchedBlocks));
                }
            });
        }
    });

    public static final MicBuffer MIC_BUFFER = new MicBuffer(clipBytes -> {
        System.out.println("Voice clip gotcha! (16Khz?)" + clipBytes.length);
        VOSK_STT.transcribeAsync(clipBytes);
    });

    @Override
    public String getPluginId() {
        return "ifyousayablockthatblockisdeleted";
    }

    @Override
    public void initialize(VoicechatApi api) {
        System.out.println("IfYouSayABlockThatBlockIsDeleted SVC plugin initialized!");
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(ClientSoundEvent.class, this::OnClientSound);
    }

    private void OnClientSound(ClientSoundEvent event) {
        short[] rawAudio = event.getRawAudio();
        MIC_BUFFER.addSamples(rawAudio, 3);
    }
}