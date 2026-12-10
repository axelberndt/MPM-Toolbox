package mpmToolbox.gui.audio;

import com.alee.laf.menu.WebMenuItem;
import com.alee.laf.menu.WebPopupMenu;
import mpmToolbox.gui.Settings;
import mpmToolbox.projectData.audio.SpectrogramImage;
import mpmToolbox.projectData.audio.SpectrogramRegion;
import mpmToolbox.projectData.audio.Audio;
import mpmToolbox.projectData.alignment.Note;
import mpmToolbox.projectData.alignment.PianoRoll;
import mpmToolbox.gui.audio.utilities.SpectrogramSpecs;
import mpmToolbox.supplementary.Tools;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;

/**
 * This class represents the spectrogram display in the audio tab.
 * @author Axel Berndt
 */
public class SpectrogramPanel extends PianoRollPanel {
    private final SpectrogramSpecs spectrogramSpecs;// the panel to specify the spectrogram
    private double samplesPerPixel = 0.0;           // this value is part of the transformation process of the spectrogram image
    private int imageWidth = 1;                     // the width of the spectrogram image, part of the transformation process of the spectrogram image
    private int horizontalOffset = 0;               // the x-offset of the spectrogram image, part of the transformation process of the spectrogram image
    private boolean updateZoom = true;              // this is set true to trigger a recomputing of the above variables during repaint
    private boolean updateScroll = true;            // this is set true to trigger recomputing of horizontalOffset during repaint
    private final JButton settingsButton = new JButton("New Spectrogram...");
    private SpectrogramRegion selectedRegion;
    private boolean regionSelectionEnabled;
    private Point selectionAnchor;
    private boolean suppressSelectionClick;
    private Audio selectionAudio;

    /**
     * Creates a spectrogram panel for the given audio document.
     * @param parent audio document data displayed by this panel
     */
    protected SpectrogramPanel(AudioDocumentData parent) {
        super(parent, "Select an audio recording and performance via the SyncPlayer.");
        this.spectrogramSpecs = new SpectrogramSpecs(this);
        this.settingsButton.addActionListener(event -> this.spectrogramSpecs.showDialog());
    }

    /**
     * Determines whether annotation overlays should be rendered.
     * @return {@code true} when the base panel is visible and a spectrogram image is available
     */
    @Override
    protected boolean isContentVisible() {
        return super.isContentVisible()
                && (this.parent.getSpectrogramImage() != null)
                && !this.noData.isShowing();
    }

    /**
     * Returns the identifier used to associate annotations with this panel.
     * @return the spectrogram annotation pane identifier
     */
    @Override
    protected String getAnnotationPaneId() {
        return "spectrogram";
    }

    /**
     * Paints the spectrogram, alignment overlay, annotations, cursors, and selected region.
     * @param g graphics context supplied by Swing
     */
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);            // this ensures that the background is filled with the standard background color

        if (this.noData.isShowing())
            return;

        SpectrogramImage spectrogramImage = this.parent.getSpectrogramImage();
        if (spectrogramImage == null)
            return;

        Graphics2D g2 = (Graphics2D) g;     // make g a Graphics2D object so we can use its extended drawing features

        if (this.updateZoom && (this.getWidth() > 0)) {     // with width 0 (not yet laid out) the metrics would be invalid; keep the flag until the panel has a size
            this.samplesPerPixel = (double) (this.parent.getRightmostSample() - this.parent.getLeftmostSample() + 1) / this.getWidth();
            this.imageWidth = (int) Math.round((double) this.parent.getAudio().getNumberOfSamples() / this.samplesPerPixel);
            this.updateZoom = false;
        }
        if (this.updateScroll && (this.samplesPerPixel > 0.0) && !Double.isInfinite(this.samplesPerPixel)) {
//            this.horizontalOffset = (int) Math.round((double) -this.parent.getLeftmostSample() / this.samplesPerPixel);
            this.horizontalOffset = (int) Math.round((spectrogramImage.getStartOffsetSamples() - this.parent.getLeftmostSample()) / this.samplesPerPixel);
            this.updateScroll = false;
        }

        g2.drawImage(spectrogramImage, this.horizontalOffset, 0, this.imageWidth, this.getHeight(), this);
        spectrogramImage.drawRegions(g2, this.horizontalOffset, this.imageWidth, this.getHeight(),
                (double) parent.getAudio().getNumberOfSamples() / parent.getAudio().getFrameRate());
        this.drawPianoRoll(g2);
        this.drawPlaybackCursor(g2);

        this.paintAnnotations(g2, spectrogramImage.getMinFrequency(), spectrogramImage.getMaxFrequency());
        if (selectedRegion != null) {
            double sampleRate = parent.getAudio().getFrameRate();
            double x0 = (selectedRegion.startTime * sampleRate - parent.getLeftmostSample()) / samplesPerPixel;
            double x1 = (selectedRegion.endTime * sampleRate - parent.getLeftmostSample()) / samplesPerPixel;
            double range = Math.log(spectrogramImage.getMaxFrequency() / spectrogramImage.getMinFrequency());
            double y0 = Math.log(spectrogramImage.getMaxFrequency() / selectedRegion.maxFrequency) / range * getHeight();
            double y1 = Math.log(spectrogramImage.getMaxFrequency() / selectedRegion.minFrequency) / range * getHeight();
            java.awt.geom.Rectangle2D box = new java.awt.geom.Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0);
            g2.setColor(new Color(80, 180, 255, 45));
            g2.fill(box);
            g2.setColor(new Color(80, 180, 255));
            g2.draw(box);
        }

        if (this.drawMouseCursor(g2)) {                 // draw the mouse cursor
            int annotationRow = 2;
            if (this.mouseInThisPanel() && this.getWidth() > 0 && this.getHeight() > 0
                    && this.mousePositionY >= 0 && this.mousePositionY < this.getHeight()) {
                double frequency = frequencyAtY(this.mousePositionY, this.getHeight(),
                        spectrogramImage.getMinFrequency(), spectrogramImage.getMaxFrequency());
                int mouseX = this.parent.getMouseCursor().getAudioX();
                if (mouseX >= 0 && mouseX < this.getWidth()) {
                    Note note = this.getNoteAt((double) mouseX / this.getWidth(),
                            (double) this.mousePositionY / this.getHeight());
                    if (note != null) {
                        double sampleRate = this.parent.getAudio().getFrameRate();
                        double fromMilliseconds = this.parent.getLeftmostSample() * 1000.0 / sampleRate;
                        double toMilliseconds = this.parent.getRightmostSample() * 1000.0 / sampleRate;
                        drawHarmonicLines(g2, frequency, note.getMillisecondsDate(), note.getMillisecondsDateEnd(),
                                fromMilliseconds, toMilliseconds, this.getWidth(), this.getHeight(),
                                spectrogramImage.getMinFrequency(), spectrogramImage.getMaxFrequency());
                    }
                }
                double duration = (double) this.parent.getAudio().getNumberOfSamples()
                        / this.parent.getAudio().getFrameRate();
                double time = ((double) this.parent.getMouseCursor().getAudioX() - this.horizontalOffset)
                        / this.imageWidth * duration;
                Double decibels = spectrogramImage.getDecibelsAt(time, frequency, duration);
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawString("Frequency: " + Tools.round(frequency, 2) + " Hz", 2, Settings.getDefaultFontSize());
                g2.drawString("MIDI No.: " + Tools.round(frequencyToMidi(frequency), 2), 2,
                        Settings.getDefaultFontSize() * 2.25f);
                g2.drawString("Level: " + ((decibels == null) ? "unavailable" : Tools.round(decibels, 2) + " dB"), 2,
                        Settings.getDefaultFontSize() + (int) (Settings.getDefaultFontSize() * 1.4f) * 2);
                annotationRow = 3;
            }
            long sampleIndex = this.parent.getMouseCursor().getSample();
            double millisec = Tools.round(((double) sampleIndex / this.parent.getAudio().getFrameRate()) * 1000.0, 2);
            this.paintAnnotationMouseInfo(g2, millisec, annotationRow);
        }
    }

    /**
     * Converts a vertical pixel position to frequency on the spectrogram's logarithmic scale.
     * @param y vertical position, with zero at the top
     * @param height height of the spectrogram in pixels
     * @param minFrequency lowest displayed frequency in Hz
     * @param maxFrequency highest displayed frequency in Hz
     * @return frequency in Hz at the given vertical position
     */
    static double frequencyAtY(double y, double height, double minFrequency, double maxFrequency) {
        return maxFrequency / Math.pow(maxFrequency / minFrequency, y / height);
    }

    /**
     * Draws up to ten overtones of the hovered frequency within the note's visible time span.
     * @param graphics graphics context for the spectrogram
     * @param frequency hovered frequency in Hz
     * @param noteStart note onset in milliseconds
     * @param noteEnd note offset in milliseconds
     * @param viewStart visible interval start in milliseconds
     * @param viewEnd visible interval end in milliseconds
     * @param width panel width in pixels
     * @param height panel height in pixels
     * @param minFrequency lowest displayed frequency in Hz
     * @param maxFrequency highest displayed frequency in Hz
     */
    static void drawHarmonicLines(Graphics2D graphics, double frequency, double noteStart, double noteEnd,
                                  double viewStart, double viewEnd, int width, int height,
                                  double minFrequency, double maxFrequency) {
        if (width <= 0 || height <= 0 || !Double.isFinite(frequency) || frequency <= 0
                || !Double.isFinite(minFrequency) || !Double.isFinite(maxFrequency)
                || minFrequency <= 0 || maxFrequency <= minFrequency
                || !Double.isFinite(noteStart) || !Double.isFinite(noteEnd)
                || !Double.isFinite(viewStart) || !Double.isFinite(viewEnd)
                || viewEnd <= viewStart || noteEnd <= noteStart)
            return;

        double scale = width / (viewEnd - viewStart);
        int xStart = (int) Math.round(Math.max(0, Math.min(width, (noteStart - viewStart) * scale)));
        int xEnd = (int) Math.round(Math.max(0, Math.min(width, (noteEnd - viewStart) * scale)));
        if (xStart >= xEnd)
            return;

        Graphics2D harmonics = (Graphics2D) graphics.create();
        try {
            Color cursorColor = Settings.scoreNoteColorHighlighted;
            harmonics.setColor(new Color(cursorColor.getRed(), cursorColor.getGreen(), cursorColor.getBlue(), 140));
            double logRange = Math.log(maxFrequency / minFrequency);
            for (int multiple = 2; multiple <= 11; multiple++) {
                double harmonic = multiple * frequency;
                if (harmonic > maxFrequency)
                    break;
                if (harmonic < minFrequency)
                    continue;
                int harmonicY = (int) Math.round(Math.log(maxFrequency / harmonic) / logRange * height);
                if (harmonicY >= 0 && harmonicY < height)
                    harmonics.drawLine(xStart, harmonicY, xEnd - 1, harmonicY);
            }
        } finally {
            harmonics.dispose();
        }
    }

    /**
     * Converts a frequency in Hz to its equal-tempered MIDI pitch number.
     * @param frequency frequency in Hz
     * @return MIDI pitch number, which may be fractional
     */
    static double frequencyToMidi(double frequency) {
        return 69.0 + 12.0 * Math.log(frequency / 440.0) / Math.log(2.0);
    }

    /**
     * Finds the equal-tempered MIDI pitch at a vertical pixel position on the spectrogram.
     * @param y vertical position, with zero at the top
     * @param height height of the spectrogram in pixels
     * @param minFrequency lowest displayed frequency in Hz
     * @param maxFrequency highest displayed frequency in Hz
     * @return MIDI pitch number at the given vertical position
     */
    static double midiPitchAtY(double y, double height, double minFrequency, double maxFrequency) {
        return frequencyToMidi(frequencyAtY(y, height, minFrequency, maxFrequency));
    }

    /**
     * Finds the vertical pixel position of a MIDI pitch on the spectrogram's logarithmic scale.
     * @param pitch MIDI pitch number
     * @param height height of the spectrogram in pixels
     * @param minFrequency lowest displayed frequency in Hz
     * @param maxFrequency highest displayed frequency in Hz
     * @return vertical pixel position, with zero at the top
     */
    static double yAtMidiPitch(double pitch, double height, double minFrequency, double maxFrequency) {
        double minPitch = frequencyToMidi(minFrequency);
        double maxPitch = frequencyToMidi(maxFrequency);
        return (maxPitch - pitch) / (maxPitch - minPitch) * height;
    }

    /**
     * Finds the vertical position of a PianoRoll row, aligning its center with its MIDI pitch.
     * @param row PianoRoll row index; row p represents MIDI pitch p
     * @param height height of the spectrogram in pixels
     * @param minFrequency lowest displayed frequency in Hz
     * @param maxFrequency highest displayed frequency in Hz
     * @return vertical pixel position of the row center, with zero at the top
     */
    static double yAtPianoRollRow(double row, double height, double minFrequency, double maxFrequency) {
        // PianoRoll stores MIDI pitch p in row p, so its row center is at p + 0.5.
        return yAtMidiPitch(row - 0.5, height, minFrequency, maxFrequency);
    }

    /**
     * Draws the alignment's MIDI-pitch rows over the spectrogram, scaled to its frequency range.
     * @param g2d graphics context to draw into
     * @return {@code true} if a piano roll was drawn
     */
    @Override
    protected boolean drawPianoRoll(Graphics2D g2d) {
        SpectrogramImage spectrogramImage = parent.getSpectrogramImage();
        if (spectrogramImage == null || parent.getAlignment() == null || getWidth() <= 0 || getHeight() <= 0)
            return false;

        double minFrequency = spectrogramImage.getMinFrequency();
        double maxFrequency = spectrogramImage.getMaxFrequency();
        double minPitch = frequencyToMidi(minFrequency);
        double maxPitch = frequencyToMidi(maxFrequency);
        if (!Double.isFinite(minPitch) || !Double.isFinite(maxPitch) || maxPitch <= minPitch)
            return false;

        double fromMilliseconds = ((double) parent.getLeftmostSample() / parent.getAudio().getFrameRate()) * 1000.0;
        double toMilliseconds = ((double) parent.getRightmostSample() / parent.getAudio().getFrameRate()) * 1000.0;
        PianoRoll pianoRoll = retrievePianoRoll(fromMilliseconds, toMilliseconds, getWidth(), 128);
        if (pianoRoll == null)
            return false;

        AffineTransform transform = new AffineTransform();
        // Map each MIDI row center to its equal-tempered frequency on the spectrogram's log axis.
        transform.translate(0.0, yAtPianoRollRow(0.0, getHeight(), minFrequency, maxFrequency));
        transform.scale(1.0, -getHeight() / (maxPitch - minPitch));
        Graphics2D pianoRollGraphics = (Graphics2D) g2d.create();
        try {
            pianoRollGraphics.clipRect(0, 0, getWidth(), getHeight());
            pianoRollGraphics.drawImage(pianoRoll, transform, this);
        } finally {
            pianoRollGraphics.dispose();
        }
        return true;
    }

    /**
     * Finds the alignment note under a panel-relative position using the spectrogram frequency scale.
     * @param x horizontal position relative to the panel, in the range [0, 1]
     * @param y vertical position relative to the panel, in the range [0, 1]
     * @return note under the position, or {@code null} if there is none
     */
    @Override
    protected Note getNoteAt(double x, double y) {
        SpectrogramImage spectrogramImage = parent.getSpectrogramImage();
        if (spectrogramImage == null || getHeight() <= 0)
            return null;

        double minFrequency = spectrogramImage.getMinFrequency();
        double maxFrequency = spectrogramImage.getMaxFrequency();
        double minPitch = frequencyToMidi(minFrequency);
        double maxPitch = frequencyToMidi(maxFrequency);
        if (!Double.isFinite(minPitch) || !Double.isFinite(maxPitch) || maxPitch <= minPitch)
            return null;

        double pitch = midiPitchAtY(y * getHeight(), getHeight(), minFrequency, maxFrequency);
        int midiPitch = (int) Math.floor(pitch + 0.5);
        // Hit-test the center of the selected MIDI row, matching the rendered bar's center frequency.
        return super.getNoteAt(x, 1.0 - (midiPitch + 0.5) / 128.0);
    }

    /**
     * Marks the spectrogram image's zoom-dependent display metrics for recomputation.
     */
    public void updateZoom() {
        this.updateZoom = true;
        this.updateScroll();
    }

    /**
     * Marks the horizontal spectrogram offset for recomputation after scrolling.
     */
    public void updateScroll() {
        this.updateScroll = true;
    }

    /**
     * Updates the panel controls and settings state for the currently selected audio.
     */
    @Override
    protected void setAudio() {
        if (selectionAudio != parent.getAudio()) {
            selectionAudio = parent.getAudio();
            clearSelectedRegion();
        }
        if (this.parent.getAudio() == null) {
            this.remove(this.settingsButton);
            this.add(this.noData);
            this.spectrogramSpecs.audioChanged();
            return;
        }

        this.remove(this.noData);
        this.updateZoom();                              // the audio (and thus the view metrics) may have changed
        if (this.parent.getSpectrogramImage() == null)
            this.add(this.settingsButton);
        else
            this.remove(this.settingsButton);
        this.spectrogramSpecs.audioChanged();
        this.revalidate();
    }

    /**
     * Recalculates display metrics when the panel is resized.
     * @param e resize event
     */
    @Override
    public void componentResized(ComponentEvent e) {
        this.updateZoom();
        super.componentResized(e);
    }

    /**
     * Delegates mouse-entry handling unless the panel has no audio data.
     * @param e mouse event
     */
    @Override
    public void mouseEntered(MouseEvent e) {
        if (this.noData.isShowing())
            return;

        super.mouseEntered(e);
    }

    /**
     * Delegates mouse-exit handling unless the panel has no audio data.
     * @param e mouse event
     */
    @Override
    public void mouseExited(MouseEvent e) {
        if (this.noData.isShowing())
            return;

        super.mouseExited(e);
    }

    /**
     * Updates the mouse position and cursor for note or spectrogram-region selection.
     * @param e mouse-motion event
     */
    @Override
    public void mouseMoved(MouseEvent e) {
        if (this.noData.isShowing())
            return;

        super.mouseMoved(e);
        if (regionSelectionEnabled || e.isShiftDown())
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
    }

    /**
     * Handles note selection, playback shortcuts, and the spectrogram context menu.
     * @param e mouse-click event
     */
    @Override
    public void mouseClicked(MouseEvent e) {
        if (SwingUtilities.isLeftMouseButton(e) && (suppressSelectionClick || regionSelectionEnabled || e.isShiftDown())) {
            suppressSelectionClick = false;
            return;
        }
        if (this.noData.isShowing())
//        if (this.parent.getSpectrogramImage() == null)  // if no spectrogram (or even no audio)
            return;                                     // nothing to click on

        switch (e.getButton()) {
            case MouseEvent.BUTTON1:                    // left click
                super.mouseClicked(e);                  // select a note
                if (e.isAltDown())
                    this.parent.getParent().getSyncPlayer().triggerPlayback(this.parent.getSampleIndex(e.getPoint().getX()));
                break;
            case MouseEvent.BUTTON3:                    // right click = context menu
                WebPopupMenu menu = this.getContextMenu(e);

                WebMenuItem spectrogramSettings = new WebMenuItem("Spectrogram Settings");
                spectrogramSettings.addActionListener(actionEvent -> this.spectrogramSpecs.showDialog());
                menu.add(spectrogramSettings);
                WebMenuItem clearSelection = new WebMenuItem("Clear Spectrogram Selection");
                clearSelection.setEnabled(selectedRegion != null);
                clearSelection.addActionListener(event -> clearSelectedRegion());
                menu.add(clearSelection);

                menu.show(this, e.getX() - 25, e.getY());
                break;
        }
    }

    /**
     * Updates a spectrogram-region selection or delegates a piano-roll drag gesture.
     * @param e mouse-drag event
     */
    @Override
    public void mouseDragged(MouseEvent e) {
        if (this.noData.isShowing())
            return;

        if (selectionAnchor != null) {
            updateSelectedRegion(e.getPoint());
            return;
        }
        super.mouseDragged(e);
    }

    /**
     * Begins a region selection when enabled or delegates the press to the piano-roll panel.
     * @param e mouse-press event
     */
    @Override
    public void mousePressed(MouseEvent e) {
        if (SwingUtilities.isLeftMouseButton(e) && (regionSelectionEnabled || e.isShiftDown())
                && parent.getSpectrogramImage() != null) {
            selectionAnchor = e.getPoint();
            suppressSelectionClick = true;
            clearSelectedRegion();
            return;
        }
        suppressSelectionClick = false;
        super.mousePressed(e);
    }

    /**
     * Finalizes an active region selection and delegates release handling to the superclass.
     * @param e mouse-release event
     */
    @Override
    public void mouseReleased(MouseEvent e) {
        if (selectionAnchor != null) {
            updateSelectedRegion(e.getPoint());
            selectionAnchor = null;
        }
        super.mouseReleased(e);
    }

    /**
     * Updates the selected time-frequency region from the drag anchor to the current pointer.
     * @param point current pointer location in panel coordinates
     */
    private void updateSelectedRegion(Point point) {
        if (getWidth() <= 0 || getHeight() <= 0)
            return;
        SpectrogramImage image = parent.getSpectrogramImage();
        long count = parent.getAudio().getNumberOfSamples();
        double sampleRate = parent.getAudio().getFrameRate();
        double start = Math.max(0, Math.min(count, parent.getSampleIndex(Math.min(selectionAnchor.x, point.x))));
        double end = Math.max(0, Math.min(count, parent.getSampleIndex(Math.max(selectionAnchor.x, point.x))));
        double top = Math.max(0, Math.min(getHeight(), Math.min(selectionAnchor.y, point.y)));
        double bottom = Math.max(0, Math.min(getHeight(), Math.max(selectionAnchor.y, point.y)));
        if (start >= end || top >= bottom)
            return;
        selectedRegion = new SpectrogramRegion(start / sampleRate, end / sampleRate,
                frequencyAtY(bottom, getHeight(), image.getMinFrequency(), image.getMaxFrequency()),
                frequencyAtY(top, getHeight(), image.getMinFrequency(), image.getMaxFrequency()));
        spectrogramSpecs.selectionChanged();
        repaint();
    }

    /**
     * Returns the currently selected time-frequency region, if any.
     * @return selected region, or {@code null} if there is no selection
     */
    public SpectrogramRegion getSelectedRegion() {
        return selectedRegion;
    }

    /**
     * Enables or disables drag-based region selection.
     * @param enabled {@code true} to enable selection by dragging in the spectrogram
     */
    public void setRegionSelectionEnabled(boolean enabled) {
        regionSelectionEnabled = enabled;
        setCursor(Cursor.getPredefinedCursor(enabled ? Cursor.CROSSHAIR_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    /**
     * Clears the selected region and refreshes the settings dialog and panel.
     */
    public void clearSelectedRegion() {
        selectedRegion = null;
        spectrogramSpecs.selectionChanged();
        repaint();
    }

    /**
     * Delegates mouse-wheel handling unless the panel has no audio data.
     * @param e mouse-wheel event
     */
    @Override
    public void mouseWheelMoved(MouseWheelEvent e) {
        if (this.noData.isShowing())
            return;

        super.mouseWheelMoved(e);
    }

    /**
     * Refreshes the panel after a spectrogram image has been computed or replaced.
     */
    public void spectrogramUpdated() {
        this.remove(this.settingsButton);
        this.updateZoom();
        this.revalidate();
        this.repaint();
    }
}
