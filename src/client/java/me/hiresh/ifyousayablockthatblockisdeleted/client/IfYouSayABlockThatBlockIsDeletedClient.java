package me.hiresh.ifyousayablockthatblockisdeleted.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public class IfYouSayABlockThatBlockIsDeletedClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			VoiceChatImplementation.MIC_BUFFER.tick();
		});
	}
}