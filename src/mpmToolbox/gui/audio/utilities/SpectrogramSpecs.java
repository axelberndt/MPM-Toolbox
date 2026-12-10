package mpmToolbox.gui.audio.utilities;

import com.alee.laf.button.WebButton;
import com.alee.laf.checkbox.WebCheckBox;
import com.alee.laf.combobox.WebComboBox;
import com.alee.laf.label.WebLabel;
import com.alee.laf.panel.WebPanel;
import com.alee.laf.spinner.WebSpinner;
import murs.spectrogram.Window.Type;
import mpmToolbox.gui.Settings;
import mpmToolbox.gui.audio.SpectrogramPanel;
import mpmToolbox.projectData.audio.Audio;
import mpmToolbox.projectData.audio.SpectrogramDisplaySettings;
import mpmToolbox.projectData.audio.SpectrogramImage;
import mpmToolbox.projectData.audio.SpectrogramRegion;

import javax.swing.*;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.text.ParseException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/** Spectrogram analysis settings and live, data-backed display adjustments.
 *  @author Axel Berndt
 *  @author Lars Engeln
 */
public class SpectrogramSpecs extends WebPanel {
    protected final SpectrogramPanel parent;
    private final WebComboBox window = new WebComboBox(Type.values());
    private final WebSpinner shortScale = new WebSpinner(new SpinnerNumberModel(0.125, 0.001, 10.0, 0.05));
    private final WebSpinner longScale = new WebSpinner(new SpinnerNumberModel(1.0, 0.001, 10.0, 0.05));
    private final WebSpinner framesPerSecond = new WebSpinner(new SpinnerNumberModel(100, 1, 10000, 1));
    private final WebSpinner minFreq = new WebSpinner(new SpinnerNumberModel(44.0, 1.0, 24000.0, 1.0));
    private final WebSpinner maxFreq = new WebSpinner(new SpinnerNumberModel(11250.0, 1.0, 24000.0, 1.0));
    private final WebSpinner bins = new WebSpinner(new SpinnerNumberModel(1, 1, 1000, 1));
    private final WebComboBox palette = new WebComboBox(SpectrogramDisplaySettings.Palette.values());
    private final WebSpinner lowest = new WebSpinner(new SpinnerNumberModel(-120.0, -150.0, 10.0, 1.0));
    private final WebSpinner highest = new WebSpinner(new SpinnerNumberModel(0.0, -150.0, 10.0, 1.0));
    private final WebSpinner midpoint = new WebSpinner(new SpinnerNumberModel(0.5, 0.0, 1.0, 0.01));
    private final WebButton compute = new WebButton("Compute New Spectrogram");
    private final WebLabel regionStatus = new WebLabel("Entire recording");
    private final SpectrogramHistogram histogram = new SpectrogramHistogram(this::setDisplaySettings);
    private final Timer renderTimer = new Timer(120, event -> renderDisplay());
    private SpectrogramDisplaySettings displaySettings = SpectrogramDisplaySettings.defaults();
    private JDialog dialog;
    private Audio audio;
    private Audio frameRateAudio;
    private SpectrogramImage source;
    private SwingWorker<SpectrogramImage, Void> renderer;
    private SwingWorker<SpectrogramHistogram.Distribution, Void> statistics;
    private long revision;
    private boolean syncing;
    private boolean computing;

    /**
     * Creates the analysis and display controls for a spectrogram panel.
     *
     * @param parent the panel whose spectrogram and region selection these controls manage
     */
    public SpectrogramSpecs(SpectrogramPanel parent) {
        super(new BorderLayout(8, 8));
        this.parent = parent;
        setPadding(Settings.paddingInDialogs);
        renderTimer.setRepeats(false);
        prepareSpinner(shortScale, "999.999");
        prepareSpinner(longScale, "999.999");
        prepareSpinner(framesPerSecond, "10000");
        prepareSpinner(minFreq, "100000.0");
        prepareSpinner(maxFreq, "100000.0");
        prepareSpinner(bins, "1000");
        prepareSpinner(lowest, "-1000.0");
        prepareSpinner(highest, "1000.0");
        prepareSpinner(midpoint, "0.00");
        prepareComboBox(window);
        prepareComboBox(palette);
        compute.setPadding(Settings.paddingInDialogs);
        compute.setMinimumHeight(compute.getFontMetrics(compute.getFont()).getHeight()
                + 2 * Settings.paddingInDialogs);
        WebPanel analysis = new WebPanel(new GridBagLayout());
        analysis.setBorder(whiteTitleBorder("Analysis"));
        addSetting(analysis, "Window", window);
        addSetting(analysis, "Short window scale", shortScale);
        addSetting(analysis, "Long window scale", longScale);
        addSetting(analysis, "Frames per Second", framesPerSecond);
        framesPerSecond.setToolTipText("Hop size = sample rate / frames per second, truncated to a whole sample.");
        addSetting(analysis, "Lowest frequency (Hz)", minFreq);
        addSetting(analysis, "Highest frequency (Hz)", maxFreq);
        addSetting(analysis, "Bins per semitone", bins);
        WebButton midi = new WebButton("Align Frequencies with MIDI Pitches");
        midi.setPadding(Settings.paddingInDialogs);
        midi.addActionListener(event -> {
            minFreq.setValue(8.1757989156);
            maxFreq.setValue(12543.8539514160);
        });
        addFullWidthRow(analysis, midi);
        addFullWidthRow(analysis, compute);
        WebCheckBox selectArea = new WebCheckBox("Select area (drag in spectrogram)");
        selectArea.setPadding(Settings.paddingInDialogs);
        selectArea.addActionListener(event -> parent.setRegionSelectionEnabled(selectArea.isSelected()));
        WebButton clearArea = new WebButton("Clear selection");
        clearArea.setPadding(Settings.paddingInDialogs);
        clearArea.addActionListener(event -> parent.clearSelectedRegion());
        addRow(analysis, selectArea, clearArea);
        addFullWidthRow(analysis, regionStatus);
        compute.addActionListener(event -> updateSpectrogramImage());
        add(analysis, BorderLayout.NORTH);

        WebPanel display = new WebPanel(new BorderLayout(8, 8));
        display.setBorder(whiteTitleBorder("Display"));
        WebPanel controls = new WebPanel(new GridBagLayout());
        addSetting(controls, "Color coding", palette);
        addSetting(controls, "Lowest decibel", lowest);
        addSetting(controls, "Highest decibel", highest);
        addSetting(controls, "Map normalized 0.5 to", midpoint);
        display.add(controls, BorderLayout.NORTH);
        display.add(histogram, BorderLayout.CENTER);
        add(display, BorderLayout.CENTER);

        palette.addActionListener(event -> displayControlsChanged());
        lowest.addChangeListener(event -> displayControlsChanged());
        highest.addChangeListener(event -> displayControlsChanged());
        midpoint.addChangeListener(event -> displayControlsChanged());
    }

    /**
     * Creates a titled border with white title text.
     *
     * @param title the text to display on the border
     * @return the configured border
     */
    private static TitledBorder whiteTitleBorder(String title) {
        TitledBorder border = BorderFactory.createTitledBorder(title);
        border.setTitleColor(Color.WHITE);
        return border;
    }

    /**
     * Adds a padded label and its control to the next settings row.
     *
     * @param panel the panel using GridBagLayout
     * @param label the text identifying the setting
     * @param control the component used to edit the setting
     */
    private static void addSetting(WebPanel panel, String label, JComponent control) {
        WebLabel settingLabel = new WebLabel(label);
        settingLabel.setPadding(Settings.paddingInDialogs);
        addRow(panel, settingLabel, control);
    }

    /**
     * Sizes a spinner based on a representative value and the dialog padding.
     *
     * @param spinner the spinner to size
     * @param widthExample the text used to measure the spinner's width
     */
    private static void prepareSpinner(WebSpinner spinner, String widthExample) {
        int strWidth = spinner.getFontMetrics(spinner.getFont()).stringWidth(widthExample);
        spinner.setMinimumWidth(strWidth);
        spinner.setMaximumWidth(strWidth);
        spinner.setMinimumHeight(spinner.getFontMetrics(spinner.getFont()).getHeight()
                + 2 * Settings.paddingInDialogs);
    }

    /**
     * Applies the dialog padding and width limits to a combo box.
     *
     * @param comboBox the combo box to configure
     */
    private static void prepareComboBox(WebComboBox comboBox) {
        comboBox.setPadding(Settings.paddingInDialogs);
        comboBox.setMinimumWidth(120);
        comboBox.setMaximumWidth(170);
    }

    /**
     * Adds a two-column row with a fixed left component and an expanding right component.
     *
     * @param panel the panel using GridBagLayout
     * @param label the component in the left column
     * @param control the component in the right column
     */
    private static void addRow(WebPanel panel, Component label, Component control) {
        int row = nextRow(panel);
        GridBagConstraints left = new GridBagConstraints();
        left.gridx = 0;
        left.gridy = row;
        left.anchor = GridBagConstraints.WEST;
        left.insets = new Insets(2, 4, 2, 8);
        panel.add(label, left);

        GridBagConstraints right = new GridBagConstraints();
        right.gridx = 1;
        right.gridy = row;
        right.weightx = 1;
        right.fill = GridBagConstraints.HORIZONTAL;
        right.insets = new Insets(2, 4, 2, 4);
        panel.add(control, right);
    }

    /**
     * Adds a component spanning both columns of the next row.
     *
     * @param panel the panel using GridBagLayout
     * @param component the component to add
     */
    private static void addFullWidthRow(WebPanel panel, Component component) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = nextRow(panel);
        constraints.gridwidth = 2;
        constraints.anchor = GridBagConstraints.WEST;
        constraints.insets = new Insets(2, 4, 2, 4);
        panel.add(component, constraints);
    }

    /**
     * Finds the first row after all existing components, accounting for row spans.
     *
     * @param panel the panel using GridBagLayout
     * @return the zero-based index of the next row
     */
    private static int nextRow(WebPanel panel) {
        GridBagLayout layout = (GridBagLayout) panel.getLayout();
        int nextRow = 0;
        for (Component component : panel.getComponents()) {
            GridBagConstraints constraints = layout.getConstraints(component);
            nextRow = Math.max(nextRow, constraints.gridy + constraints.gridheight);
        }
        return nextRow;
    }

    /**
     * Refreshes the controls for the current recording and brings the modeless settings dialog to the front.
     */
    public void showDialog() {
        if (dialog == null) {
            dialog = new JDialog(SwingUtilities.getWindowAncestor(parent), "Spectrogram Settings", Dialog.ModalityType.MODELESS);
            dialog.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
            dialog.setContentPane(this);
            dialog.setIconImages(Settings.getIcons(null));
            dialog.pack();
            int maxWidth = 720;
            dialog.setSize(Math.min(dialog.getWidth(), maxWidth), dialog.getHeight());
            dialog.setLocationRelativeTo(parent);
        }
        audioChanged();
        dialog.setVisible(true);
        dialog.toFront();
    }

    /**
     * Refreshes the controls and histogram for the current recording without deriving new display settings.
     */
    public void audioChanged() {
        audioChanged(false);
    }

    /**
     * Cancels stale display work and refreshes the controls and histogram for the current recording.
     *
     * @param initializeDisplay whether to derive display settings from the new histogram if no regions
     *                          exist and the display state has not changed in the meantime
     */
    private void audioChanged(boolean initializeDisplay) {
        ++revision;
        renderTimer.stop();
        if (renderer != null)
            renderer.cancel(true);
        if (statistics != null)
            statistics.cancel(true);
        audio = parent.parent.getAudio();
        source = audio == null ? null : audio.getSpectrogramImage();
        if (audio != null && audio != frameRateAudio) {
            frameRateAudio = audio;
            int storedRate = source == null ? 0 : source.getBinsPerSecond();
            int hopSize = source == null ? 0 : source.getHopSize();
            int initialRate = storedRate > 0 ? storedRate
                    : Math.max(1, (int) Math.round(audio.getSampleRate() / (hopSize > 0 ? hopSize : 1024.0)));
            framesPerSecond.setValue(Math.max(1, Math.min(10000, initialRate)));
        } else if (source != null && source.getBinsPerSecond() > 0) {
            framesPerSecond.setValue(Math.max(1, Math.min(10000, source.getBinsPerSecond())));
        }
        if (source != null)
            setControls(source.getDisplaySettings());
        else
            setControls(SpectrogramDisplaySettings.defaults());
        histogram.setDistribution(null);
        histogram.setSettings(displaySettings);
        boolean available = source != null && source.getLogSpectrogram() != null && source.getLogSpectrogram().isDecibels();
        palette.setEnabled(available);
        lowest.setEnabled(available);
        highest.setEnabled(available);
        midpoint.setEnabled(available);
        histogram.setEnabled(available);
        compute.setEnabled(audio != null && !computing);
        if (!available)
            return;
        if (source.hasPendingDisplayRender())
            renderTimer.restart();
        SpectrogramImage target = source;
        long histogramRevision = revision;
        statistics = new SwingWorker<SpectrogramHistogram.Distribution, Void>() {
            /**
             * Computes histogram statistics for the captured spectrogram.
             *
             * @return the distribution of spectrogram values
             */
            @Override
            protected SpectrogramHistogram.Distribution doInBackground() {
                return new SpectrogramHistogram.Distribution(target);
            }

            /**
             * Updates the histogram only if the result still belongs to the current source.
             */
            @Override
            protected void done() {
                if (isCancelled() || source != target)
                    return;
                try {
                    SpectrogramHistogram.Distribution distribution = get();
                    histogram.setDistribution(distribution);
                    if (initializeDisplay && revision == histogramRevision && !target.hasRegions())
                        setDisplaySettings(distribution.displaySettings(displaySettings.palette));
                } catch (CancellationException e) {
                    // Replaced by a different recording or analysis.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    showError(e.getCause());
                }
            }
        };
        statistics.execute();
    }

    /**
     * Applies user edits when the controls are not being synchronized and the decibel range is valid.
     */
    private void displayControlsChanged() {
        if (syncing)
            return;
        float low = ((Number) lowest.getValue()).floatValue();
        float high = ((Number) highest.getValue()).floatValue();
        if (low >= high) {
            return;
        }
        setDisplaySettings(new SpectrogramDisplaySettings(
                (SpectrogramDisplaySettings.Palette) palette.getSelectedItem(), low, high,
                ((Number) midpoint.getValue()).floatValue()));
    }

    /**
     * Synchronizes the controls and histogram without treating the updates as user edits.
     *
     * @param settings the display settings to show
     */
    private void setControls(SpectrogramDisplaySettings settings) {
        syncing = true;
        try {
            displaySettings = settings;
            palette.setSelectedItem(settings.palette);
            lowest.setValue((double) settings.lowestDecibel);
            highest.setValue((double) settings.highestDecibel);
            midpoint.setValue((double) settings.midRemap);
            histogram.setSettings(settings);
        } finally {
            syncing = false;
        }
    }

    /**
     * Applies display settings to the controls and current image and schedules a fresh render.
     *
     * @param settings the display settings to apply
     */
    private void setDisplaySettings(SpectrogramDisplaySettings settings) {
        setControls(settings);
        if (audio != null && audio.getSpectrogramImage() != null)
            audio.getSpectrogramImage().setDisplaySettings(settings);
        ++revision;
        if (renderer != null)
            renderer.cancel(true);
        renderTimer.restart();
    }

    /**
     * Starts a background render using the current display settings and existing analysis data.
     */
    private void renderDisplay() {
        if (source == null || source.getLogSpectrogram() == null)
            return;
        Audio targetAudio = audio;
        SpectrogramImage target = source;
        SpectrogramImage expected = targetAudio.getSpectrogramImage();
        SpectrogramDisplaySettings settings = displaySettings;
        long request = revision;
        renderer = new SwingWorker<SpectrogramImage, Void>() {
            /**
             * Renders the captured spectrogram with the requested display settings.
             *
             * @return the spectrogram image for those settings
             */
            @Override
            protected SpectrogramImage doInBackground() {
                return target.withDisplaySettings(settings);
            }

            /**
             * Installs the rendered image and repaints the panel if the request is still current.
             */
            @Override
            protected void done() {
                if (isCancelled() || request != revision || audio != targetAudio
                        || targetAudio.getSpectrogramImage() != expected)
                    return;
                try {
                    targetAudio.setSpectrogramImage(get());
                    parent.repaint();
                } catch (CancellationException e) {
                    // A more recent display request supersedes this image.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    showError(e.getCause());
                }
            }
        };
        renderer.execute();
    }

    /**
     * Gets the settings currently shown in the display controls.
     *
     * @return the current palette, decibel bounds, and midpoint remapping
     */
    public SpectrogramDisplaySettings getDisplaySettings() {
        return displaySettings;
    }

    /**
     * Updates the analysis controls to reflect whether a region or the entire recording will be analyzed.
     */
    public void selectionChanged() {
        SpectrogramRegion region = parent.getSelectedRegion();
        regionStatus.setText(region == null ? "Entire recording"
                : String.format(java.util.Locale.ROOT, "%.2f-%.2f s, %.1f-%.1f Hz",
                region.startTime, region.endTime, region.minFrequency, region.maxFrequency));
        compute.setText(region == null ? "Compute New Spectrogram" : "Recompute Selected Area");
        minFreq.setEnabled(region == null);
        maxFreq.setEnabled(region == null);
    }

    /**
     * Clears the busy state and refreshes the panel if the computation succeeded for the current recording.
     *
     * @param target the recording for which analysis was requested
     * @param image the computed spectrogram image, or {@code null} if none was produced
     * @param initializeDisplay whether to initialize display settings from the resulting histogram when applicable
     */
    public void computationFinished(Audio target, SpectrogramImage image, boolean initializeDisplay) {
        computing = false;
        compute.setEnabled(parent.parent.getAudio() != null);
        if (target == parent.parent.getAudio() && image != null) {
            parent.spectrogramUpdated();
            audioChanged(initializeDisplay);
        }
    }

    /**
     * Validates the analysis settings and starts a background computation for the selected region
     * or entire recording.
     */
    public void updateSpectrogramImage() {
        Audio target = parent.parent.getAudio();
        if (target == null || computing)
            return;
        int binsPerSecond;
        try {
            framesPerSecond.commitEdit();
            binsPerSecond = binsPerSecond(target.getSampleRate(),
                    ((Number) framesPerSecond.getValue()).doubleValue());
        } catch (ParseException | IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this,
                    "Frames per Second must be a positive whole number, no greater than the sample rate, and yield a hop size within the integer range.",
                    "Invalid analysis settings", JOptionPane.ERROR_MESSAGE);
            return;
        }
        double shortValue = ((Number) shortScale.getValue()).doubleValue();
        double longValue = ((Number) longScale.getValue()).doubleValue();
        float min = ((Number) minFreq.getValue()).floatValue();
        float max = ((Number) maxFreq.getValue()).floatValue();
        SpectrogramRegion region = parent.getSelectedRegion();
        if (region != null) {
            min = (float) region.minFrequency;
            max = (float) region.maxFrequency;
        }
        if (shortValue >= longValue || min > max || max > target.getSampleRate() / 2) {
            JOptionPane.showMessageDialog(this, "Require short scale < long scale and lowest frequency <= highest frequency <= Nyquist.",
                    "Invalid analysis settings", JOptionPane.ERROR_MESSAGE);
            return;
        }
        computing = true;
        compute.setEnabled(false);
        ++revision;
        renderTimer.stop();
        if (renderer != null)
            renderer.cancel(true);
        SpectrogramComputation computation = new SpectrogramComputation(
                (Type) window.getSelectedItem(),
                binsPerSecond, min, max, ((Number) bins.getValue()).intValue(),
                shortValue, longValue, false, this);
        computation.execute();
    }

    /**
     * Validates the requested spectrogram frame rate and its implied hop size.
     *
     * @param sampleRate the audio sample rate in samples per second
     * @param framesPerSecond the requested number of spectrogram frames per second
     * @return the validated frame rate as an integer
     * @throws IllegalArgumentException if the sample rate is not positive and finite, the frame rate
     *                                  is not a positive whole number that fits in an {@code int}, or
     *                                  the hop size is outside the range from 1 to {@link Integer#MAX_VALUE}
     */
    static int binsPerSecond(double sampleRate, double framesPerSecond) {
        double hop = sampleRate / framesPerSecond;
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0
                || !Double.isFinite(framesPerSecond) || framesPerSecond <= 0.0
                || framesPerSecond > Integer.MAX_VALUE || framesPerSecond != Math.rint(framesPerSecond)
                || !Double.isFinite(hop) || hop < 1.0 || hop > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid spectrogram frame rate");
        return (int) framesPerSecond;
    }

    /**
     * Prints a display failure's stack trace and shows its message in an error dialog.
     *
     * @param error the failure to report
     */
    private void showError(Throwable error) {
        error.printStackTrace();
        JOptionPane.showMessageDialog(this, error.getMessage(), "Spectrogram display failed", JOptionPane.ERROR_MESSAGE);
    }
}
