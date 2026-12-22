package com.unsavedworld.client.gui;

import com.unsavedworld.network.DialogueChoicePayload;
import com.unsavedworld.network.DialogueOpenPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class DialogueScreen extends Screen {
	private final DialogueOpenPayload payload;

	public DialogueScreen(DialogueOpenPayload payload) {
		super(Text.literal(payload.speakerName()));
		this.payload = payload;
	}

	@Override
	protected void init() {
		super.init();
		int btnWidth = 260;
		int btnHeight = 20;
		int startX = (this.width - btnWidth) / 2;
		int startY = this.height - 96;

		addChoiceButton(startX, startY, btnWidth, btnHeight, payload.option1(), 0);
		addChoiceButton(startX, startY + 24, btnWidth, btnHeight, payload.option2(), 1);
		addChoiceButton(startX, startY + 48, btnWidth, btnHeight, payload.option3(), 2);
	}

	private void addChoiceButton(int x, int y, int w, int h, String label, int index) {
		if (label == null || label.isEmpty()) return;
		this.addDrawableChild(ButtonWidget.builder(Text.literal(label), btn -> {
			ClientPlayNetworking.send(new DialogueChoicePayload(payload.entityId(), index));
			if (this.client != null) {
				this.client.setScreen(null);
			}
		}).dimensions(x, y, w, h).build());
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		// Subtle dark panel at bottom so the Former Owner remains visible behind it
		int panelW = 300;
		int panelX = (this.width - panelW) / 2;
		int panelY = this.height - 134;
		context.fill(panelX, panelY, panelX + panelW, this.height - 18, 0xCC0A080C);
		context.fill(panelX, panelY, panelX + panelW, panelY + 1, 0xFF552222);

		String header = "<" + payload.speakerName() + "> " + payload.promptText();
		int hw = this.textRenderer.getWidth(header);
		context.drawTextWithShadow(this.textRenderer, header, (this.width - hw) / 2, panelY + 12, 0xFFE6E0E0);

		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void removed() {
		super.removed();
		com.unsavedworld.client.ClientHorrorState.cameraLockTicks = 0;
	}
}
