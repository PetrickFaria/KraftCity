package br.com.kraftcity.client.gui;

/** Keeps native widget hit tests and deferred tooltips in the same coordinate space as the panel. */
public interface GuiPanelTransform {
    void kraftcity$fitPanel(float scale, float centerX, float centerY);
    void kraftcity$restorePanel();
    int kraftcity$mouseX();
    int kraftcity$mouseY();
}
