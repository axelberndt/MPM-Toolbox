package mpmToolbox.gui.audio.utilities;

import com.alee.api.annotations.NotNull;
import com.alee.extended.window.WebProgressDialog;
import com.alee.laf.button.WebButton;
import com.alee.laf.panel.WebPanel;
import mpmToolbox.gui.Settings;
import mpmToolbox.supplementary.Tools;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

/**
 * A progress dialog that shows the progress of the spectrogram computation and a preview of the spectrogram.
 * @author Axel Berndt
 * @author Lars Engeln
 */
public class SpectrogramComputation extends WebProgressDialog {
    private final SpectrogramComputationWorker worker;
    private final SpectrogramPreview preview;
    private final Timer progressTimer;
    protected final SpectrogramSpecs parent;

    /**
     * constructor
     */
    public SpectrogramComputation(@NotNull murs.spectrogram.Window.Type window, int binsPerSecond, float minFreq,
                                  float maxFreq, int bins, double shortWindowScale, double longWindowScale,
                                  boolean normalize, @NotNull SpectrogramSpecs parent) {
        super("Computing Spectrogram");

        this.parent = parent;
        this.worker = new SpectrogramComputationWorker(window, binsPerSecond, minFreq, maxFreq, bins,
                shortWindowScale, longWindowScale, normalize, this);
        this.preview = new SpectrogramPreview(normalize);
        this.preview.setDisplaySettings(parent.getDisplaySettings());
        this.progressTimer = new Timer(100, event -> {
            this.worker.updateProgressDisplay();
            this.preview.refresh();
        });

        this.setText("Initializing multiresolution CQT ...");
        this.setIconImages(Settings.getIcons(null));
        this.setShowProgressText(true);     // true by default, this is just to be sure
        this.setModal(false);
        this.setResizable(false);
        this.setPreferredProgressWidth(getFontMetrics(this.getFont()).stringWidth("Computing Spectrogram") * 2);    // this is to ensure that the title text is fully visible
        this.cancelOnEsc();
        this.onClose(runnable -> this.cancel());

        this.setMinimum(0);
        this.setPadding(Settings.paddingInDialogs);
        this.getProgressBar().setPadding(Settings.paddingInDialogs);
        this.getProgressBar().setIndeterminate(true);

        // add a cancel button to the dialog
        WebButton cancelButton = new WebButton("Cancel");
        cancelButton.setPadding(Settings.paddingInDialogs, Settings.paddingInDialogs*2, Settings.paddingInDialogs, Settings.paddingInDialogs*2);
        cancelButton.addActionListener(actionEvent -> this.cancel());
        WebPanel buttonPanel = new WebPanel(new GridBagLayout());
        Tools.addComponentToGridBagLayout(buttonPanel, (GridBagLayout) buttonPanel.getLayout(), cancelButton, 0, 0, 1, 1, 1.0, 1.0, 0, 0, GridBagConstraints.NONE, GridBagConstraints.CENTER);
        this.getContentPane().add(buttonPanel, BorderLayout.SOUTH);
        this.setMiddleComponent(this.preview);

        this.pack();
//        this.setLocationRelativeTo(null);
    }

    /**
     * pressing ESC key cancels the computation
     */
    private void cancelOnEsc() {
        InputMap inputMap = this.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);

        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "Cancel");
        this.getRootPane().getActionMap().put("Cancel", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent actionEvent) {
                cancel();
            }
        });
    }

    /**
     * the cancel procedure
     */
    private void cancel() {
        this.worker.cancel();
    }

    /**
     * accepts a row of the spectrogram and passes it to the preview
     * @param bin the current bin index
     * @param bins the total number of bins
     * @param row the row values
     */
    public void acceptRow(int bin, int bins, float[] row) {
        this.preview.acceptRow(bin, bins, row);
    }

    @Override
    public void dispose() {
        if (this.progressTimer != null)
            this.progressTimer.stop();
        super.dispose();
    }

    /**
     * triggers the computation and this progress dialog to show up
     */
    protected void execute() {
        assert this.worker != null;
        this.worker.execute();
        this.progressTimer.start();
        this.setVisible(true);  // will be closed/disposed by the worker
    }
}
