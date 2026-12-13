package me.hiresh.ifyousayablockthatblockisdeleted.client;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;

public class VoiceChatImplementation implements VoicechatPlugin {

    public static final VoskSTT VOSK_STT = new VoskSTT(spokenText -> {
        System.out.println("[Vosk STT] Heard: " + spokenText);
    });

    public static final MicBuffer MIC_BUFFER = new MicBuffer(clipBytes -> {
        System.out.println("Voice clip gotcha! (16Khz?)" + clipBytes.length);
        VOSK_STT.transcribeAsync(clipBytes);
    });

    @Override
    public String getPluginId(){
        return "ifyousayablockthatblockisdeleted";
    }

    @Override
    public void initialize(VoicechatApi api){
        System.out.println("IfYouSayABlockThatBlockIsDeleted SVC plugin initialized!");
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(ClientSoundEvent.class, this::OnClientSound);
    }

    private void OnClientSound(ClientSoundEvent event){
        short[] rawAudio = event.getRawAudio();
        MIC_BUFFER.addSamples(rawAudio, 3);
    }
}
