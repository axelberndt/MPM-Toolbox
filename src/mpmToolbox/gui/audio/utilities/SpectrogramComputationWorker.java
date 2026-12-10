package mpmToolbox.gui.audio.utilities;

import com.alee.api.annotations.NotNull;
import murs.spectrogram.Window.Type;
import murs.spectrogram.SpectrogramProgress;
import mpmToolbox.projectData.audio.SpectrogramImage;
import mpmToolbox.projectData.audio.Audio;
import mpmToolbox.projectData.audio.SpectrogramDisplaySettings;
import mpmToolbox.projectData.audio.SpectrogramRegion;

import javax.swing.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/**
 * A usual instance of Thread blocks the GUI. So we have to execute code that takes a considerable amount of time in a SwingWorker,
 * see https://www.codementor.io/@isaib.cicourel/swingworker-in-java-du1084lyl for a tutorial.
 * @author Axel Berndt
 * @author Lars Engeln
 */
public class SpectrogramComputationWorker extends SwingWorker<SpectrogramImage, Void> {
    private final Type window;
    private final int binsPerSecond;
    private final float minFreq;
    private final float maxFreq;
    private final int bins;
    private final double shortWindowScale;
    private final double longWindowScale;
    private final boolean normalize;
    private final SpectrogramComputation parent;
    private final Audio audio;
    private final SpectrogramDisplaySettings displaySettings;
    private final SpectrogramProgress progress = new SpectrogramProgress(this::onRow);
    private volatile SpectrogramProgress.Stage stage;
    private final SpectrogramRegion region;
    private final SpectrogramImage original;


    /**
     * constructor
     */
    public SpectrogramComputationWorker(@NotNull Type window, int binsPerSecond,
                                        float minFreq, float maxFreq, int bins, double shortWindowScale,
                                        double longWindowScale, boolean normalize,
                                        @NotNull SpectrogramComputation parent) {
        super();
        this.window = window;
        this.binsPerSecond = binsPerSecond;
        this.minFreq = minFreq;
        this.maxFreq = maxFreq;
        this.bins = bins;
        this.shortWindowScale = shortWindowScale;
        this.longWindowScale = longWindowScale;
        this.normalize = normalize;
        this.parent = parent;
        this.audio = parent.parent.parent.parent.getAudio();
        this.displaySettings = parent.parent.getDisplaySettings();
        this.region = parent.parent.parent.getSelectedRegion();
        this.original = this.audio.getSpectrogramImage();
    }

    /**
     * this is where the work is done
     * @return the result is transmitted to method done()
     */
    @Override
    protected SpectrogramImage doInBackground() throws Exception {
        if (region != null) {
            SpectrogramImage image = audio.computeSpectrogramRegion(window, binsPerSecond, bins, shortWindowScale,
                    longWindowScale, progress, region, original);
            if (!isCancelled() && audio.getSpectrogramImage() == original)
                audio.setSpectrogramImage(image);
            else
                return null;
            return image;
        }
        boolean changed = this.audio.computeSpectrogram(this.window, this.binsPerSecond, this.minFreq,
                this.maxFreq, this.bins, this.shortWindowScale, this.longWindowScale, this.normalize, this.progress);
        if (isCancelled())
            return null;
        SpectrogramImage image = this.audio.getSpectrogramImage();
        if (image == null || (!changed && this.progress.getTotalBins() > 0))
            return null;
        SpectrogramImage rendered = image.withDisplaySettings(this.displaySettings);
        if (!isCancelled())
            this.audio.setSpectrogramImage(rendered);
        return rendered;
    }

    /**
     * this method is called by the spectrogram computation to pass a row of the spectrogram to the preview
     * @param stage the current stage of the computation
     * @param bin the current bin index
     * @param row the row values
     */
    private void onRow(SpectrogramProgress.Stage stage, int bin, float[] row) {
        if (isCancelled())
            return;
        this.stage = stage;
        this.parent.acceptRow(bin, this.progress.getTotalBins(), row);
    }

    /**
     * this method is called by the spectrogram computation to update the progress display
     */
    void updateProgressDisplay() {
        int total = this.progress.getTotalBins();
        int processed = this.progress.getProcessedBins();
        if (total == 0)
            return;
        this.parent.getProgressBar().setIndeterminate(false);
        this.parent.setMaximum(total + 1);
        this.parent.setProgress(processed);
        if (processed == total) {
            this.parent.setText("Rendering spectrogram ...");
        } else {
            String phase = this.stage == SpectrogramProgress.Stage.FINAL
                    ? "Combining resolutions" : "Short-window analysis";
            this.parent.setText(phase + " (" + processed + "/" + total + " rows)");
        }
    }

    /**
     * after the work is done, this "finish sequence" is executed
     */
    @Override
    protected void done() {
        SpectrogramImage image = null;
        try {
            image = this.get();
        } catch (CancellationException e) {
            // Cancellation is an expected result of the dialog's Cancel action.
        } catch (InterruptedException | ExecutionException e) {
            e.printStackTrace();
            JOptionPane.showMessageDialog(parent, e instanceof ExecutionException ? e.getCause().getMessage() : e.getMessage(),
                    "Spectrogram computation failed", JOptionPane.ERROR_MESSAGE);
        } finally {
            this.parent.parent.computationFinished(this.audio, image, this.original == null);
            this.parent.dispose();
        }
    }

    /**
     * this will cancel the process
     */
    protected void cancel() {
        this.cancel(true);          // stop the worker
    }
}
