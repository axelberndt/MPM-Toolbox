package mpmToolbox.projectData.audio;

import murs.spectrogram.Window.Type;
import murs.spectrogram.LogSpectrogram;
import mpmToolbox.supplementary.Tools;
import nu.xom.Attribute;
import nu.xom.Element;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.util.function.DoubleConsumer;
import java.util.concurrent.CancellationException;

/**
 * This class is basically a BufferedImage with some additional information about the spectrogram metrics.
 * @author Axel Berndt
 */
public class SpectrogramImage extends BufferedImage {
    private LogSpectrogram logSpectrogram;
    private SpectrogramDisplaySettings displaySettings = SpectrogramDisplaySettings.defaults();
    private SpectrogramDisplaySettings renderedDisplaySettings = displaySettings;
    private final String legacyWindowFunction;
    private final int startOffsetSamples;
    private final Type analysisWindow;
    private final int binsPerSecond;
    private final int hopSize;
    private final float minFrequency;
    private final float maxFrequency;
    private final int binsPerSemitone;
    private final double shortWindowScale;
    private final double longWindowScale;
    public final boolean normalize;
    private File file = null;
    private final ArrayList<Patch> patches = new ArrayList<>();
    private double timeExtent;
    private double sampleRate;

    static final class Patch {
        final LogSpectrogram data;
        final SpectrogramRegion region;
        final BufferedImage rendered;
        final double firstTime;
        final double frameStep;
        final Type window;
        final int hopSize;
        final int binsPerSemitone;
        final double shortWindowScale;
        final double longWindowScale;
        final double sampleRate;

        Patch(LogSpectrogram data, SpectrogramRegion region, BufferedImage rendered, double firstTime, double frameStep,
              Type window, int hopSize, int binsPerSemitone, double shortWindowScale, double longWindowScale,
              double sampleRate) {
            this.data = data;
            this.region = region;
            this.rendered = rendered;
            this.firstTime = firstTime;
            this.frameStep = frameStep;
            this.window = window;
            this.hopSize = hopSize;
            this.binsPerSemitone = binsPerSemitone;
            this.shortWindowScale = shortWindowScale;
            this.longWindowScale = longWindowScale;
            this.sampleRate = sampleRate;
        }
    }
//    private final int[] sampleLookup;

    public SpectrogramImage(BufferedImage bi, int binsPerSecond, int hopSize, float minFrequency, float maxFrequency,
                            int binsPerSemitone, boolean normalize) {
        this(bi, null, 0, null, binsPerSecond, hopSize, minFrequency, maxFrequency, binsPerSemitone,
                Double.NaN, Double.NaN, normalize);
    }

    private SpectrogramImage(BufferedImage bi, String legacyWindowFunction, int startOffsetSamples,
                             Type analysisWindow, int binsPerSecond, int hopSize,
                             float minFrequency, float maxFrequency, int binsPerSemitone,
                             double shortWindowScale, double longWindowScale, boolean normalize) {
        super(bi.getColorModel(), bi.getRaster(), bi.getColorModel().isAlphaPremultiplied(), null);

        this.legacyWindowFunction = legacyWindowFunction;
        this.startOffsetSamples = startOffsetSamples;
        this.analysisWindow = analysisWindow;
        this.binsPerSecond = binsPerSecond;
        this.hopSize = hopSize;
        this.minFrequency = minFrequency;
        this.maxFrequency = maxFrequency;
        this.binsPerSemitone = binsPerSemitone;
        this.shortWindowScale = shortWindowScale;
        this.longWindowScale = longWindowScale;
        this.normalize = normalize;

//        this.sampleLookup = new int[this.getWidth()];
//        for (int i = 0; i < this.sampleLookup.length; ++i)
//            this.sampleLookup[i] = i * this.hopSize;
    }

    public SpectrogramImage(LogSpectrogram spectrogram, Type window, int binsPerSecond, int hopSize,
                            float minFrequency, float maxFrequency, int binsPerSemitone,
                            double shortWindowScale, double longWindowScale, boolean normalize) {
        this(spectrogram.toImage(normalize), null, 0, window, binsPerSecond, hopSize, minFrequency, maxFrequency,
                binsPerSemitone, shortWindowScale, longWindowScale, normalize);
        this.logSpectrogram = spectrogram;
        if (spectrogram.getFrameCount() > 1)
            this.sampleRate = hopSize / (spectrogram.getTime(1) - spectrogram.getTime(0));
    }

    public boolean sameMetrics(Type window, int binsPerSecond, int hopSize, float minFrequency,
                               float maxFrequency, int binsPerSemitone,
                               double shortWindowScale, double longWindowScale) {
        return this.patches.isEmpty() && this.analysisWindow == window
                && this.binsPerSecond == binsPerSecond
                && this.hopSize == hopSize
                && this.minFrequency == minFrequency
                && this.maxFrequency == maxFrequency
                && this.binsPerSemitone == binsPerSemitone
                && this.shortWindowScale == shortWindowScale
                && this.longWindowScale == longWindowScale;
    }

    public LogSpectrogram getLogSpectrogram() {
        return this.logSpectrogram;
    }

    public int getBinsPerSecond() {
        return binsPerSecond;
    }

    public int getHopSize() {
        return hopSize;
    }

    public SpectrogramDisplaySettings getDisplaySettings() {
        return this.displaySettings;
    }

    public void setDisplaySettings(SpectrogramDisplaySettings settings) {
        if (settings == null)
            throw new IllegalArgumentException("Display settings are required");
        this.displaySettings = settings;
    }

    public boolean hasPendingDisplayRender() {
        return displaySettings != renderedDisplaySettings;
    }

    public SpectrogramImage withDisplaySettings(SpectrogramDisplaySettings settings) {
        SpectrogramImage image = new SpectrogramImage(renderLayers(settings), this.legacyWindowFunction,
                this.startOffsetSamples,
                this.analysisWindow, this.binsPerSecond, this.hopSize,
                this.minFrequency, this.maxFrequency, this.binsPerSemitone,
                this.shortWindowScale, this.longWindowScale, false);
        image.logSpectrogram = this.logSpectrogram;
        image.displaySettings = settings;
        image.renderedDisplaySettings = settings;
        image.file = this.file;
        for (Patch patch : patches)
            image.patches.add(new Patch(patch.data, patch.region,
                    patch.data == null ? patch.rendered : settings.render(patch.data), patch.firstTime, patch.frameStep,
                    patch.window, patch.hopSize, patch.binsPerSemitone, patch.shortWindowScale,
                    patch.longWindowScale, patch.sampleRate));
        image.timeExtent = timeExtent;
        image.sampleRate = sampleRate;
        return image;
    }

    public SpectrogramImage withRegion(LogSpectrogram data, SpectrogramRegion region, int hop,
                                       double sampleRate, long sampleCount, Type window, int bins,
                                       double shortScale, double longScale) {
        if (!data.isDecibels() || data.getFrameCount() == 0 || data.getBinCount() == 0)
            throw new IllegalArgumentException("Selected region contains no spectrogram data");
        BufferedImage canvas = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.drawImage(this, 0, 0, null);
        } finally {
            g.dispose();
        }
        SpectrogramImage image = new SpectrogramImage(canvas, legacyWindowFunction, startOffsetSamples,
                analysisWindow, binsPerSecond, hopSize,
                minFrequency, maxFrequency, binsPerSemitone, shortWindowScale, longWindowScale, false);
        image.logSpectrogram = logSpectrogram;
        image.displaySettings = displaySettings;
        image.renderedDisplaySettings = renderedDisplaySettings;
        image.file = file;
        image.timeExtent = sampleCount / sampleRate;
        image.sampleRate = sampleRate;
        image.patches.addAll(patches);
        Patch patch = new Patch(data, region, displaySettings.render(data), data.getTime(0), hop / sampleRate,
                window, hop, bins, shortScale, longScale, sampleRate);
        image.patches.add(patch);
        image.paintPatch(patch, patch.rendered, sampleCount / sampleRate);
        return image;
    }

    public SpectrogramImage retainingHigherResolutionRegions(SpectrogramImage previous, double duration) {
        this.timeExtent = duration;
        if (previous == null || previous.patches.isEmpty())
            return this;
        for (Patch patch : previous.patches) {
            if (patch.hopSize > 0 && patch.binsPerSemitone > 0 && patch.hopSize <= hopSize
                    && patch.binsPerSemitone >= binsPerSemitone
                    && (patch.hopSize < hopSize || patch.binsPerSemitone > binsPerSemitone)) {
                patches.add(patch);
                paintPatch(patch, patch.rendered, duration);
            }
        }
        return this;
    }

    void setSampleRate(double sampleRate) {
        this.sampleRate = sampleRate;
    }

    private double duration() {
        if (timeExtent > 0)
            return timeExtent;
        if (logSpectrogram != null && logSpectrogram.getFrameCount() > 1)
            return logSpectrogram.getTime(logSpectrogram.getFrameCount() - 1)
                    + logSpectrogram.getTime(1) - logSpectrogram.getTime(0);
        throw new IllegalStateException("Original spectrogram time grid is unavailable");
    }

    public boolean hasRegions() {
        return !patches.isEmpty();
    }

    private BufferedImage renderLayers(SpectrogramDisplaySettings settings) {
        if (patches.isEmpty())
            return settings.render(logSpectrogram);
        BufferedImage base = settings.render(logSpectrogram);
        BufferedImage canvas = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.drawImage(base, 0, 0, getWidth(), getHeight(), null);
        } finally {
            g.dispose();
        }
        SpectrogramImage result = new SpectrogramImage(canvas, legacyWindowFunction, startOffsetSamples,
                analysisWindow, binsPerSecond, hopSize,
                minFrequency, maxFrequency, binsPerSemitone, shortWindowScale, longWindowScale, false);
        for (Patch patch : patches) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException();
            result.paintPatch(patch, patch.data == null ? patch.rendered : settings.render(patch.data), duration());
        }
        return result;
    }

    private void paintPatch(Patch patch, BufferedImage rendered, double duration) {
        Graphics2D g = createGraphics();
        try {
            drawPatch(g, patch, rendered, duration, getWidth(), getHeight());
        } finally {
            g.dispose();
        }
    }

    /** Paint native-resolution areas separately so zooming does not lose their extra detail. */
    public void drawRegions(Graphics2D graphics, double x, double width, double height, double duration) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.translate(x, 0);
            for (Patch patch : patches)
                drawPatch(g, patch, patch.rendered, duration, width, height);
        } finally {
            g.dispose();
        }
    }

    /**
     * Returns the decibel value of the visible raster cell, or null if its analysis data is unavailable.
     * @param time time in seconds relative to the start of the displayed image
     * @param frequency frequency in Hz
     * @param duration duration represented by the displayed image in seconds
     * @return the visible cell's decibel value, or null for image-only or non-decibel data
     */
    public Double getDecibelsAt(double time, double frequency, double duration) {
        if (!Double.isFinite(time) || !Double.isFinite(frequency) || !Double.isFinite(duration)
                || duration <= 0 || time < 0 || time >= duration
                || frequency < minFrequency || frequency > maxFrequency)
            return null;

        for (int i = patches.size() - 1; i >= 0; --i) {
            Patch patch = patches.get(i);
            if (!patch.region.contains(time, frequency))
                continue;
            double framePosition = (time - patch.firstTime) / patch.frameStep;
            if (framePosition < 0 || framePosition >= patch.rendered.getWidth())
                continue;
            return rasterDecibels(patch.data, framePosition / patch.rendered.getWidth(),
                    frequency, patch.region.minFrequency, patch.region.maxFrequency);
        }
        return rasterDecibels(logSpectrogram, time / duration, frequency, minFrequency, maxFrequency);
    }

    private static Double rasterDecibels(LogSpectrogram data, double x, double frequency,
                                        double minFrequency, double maxFrequency) {
        if (data == null || !data.isDecibels() || data.getFrameCount() == 0 || data.getBinCount() == 0)
            return null;
        int frame = Math.min(data.getFrameCount() - 1, (int) (x * data.getFrameCount()));
        double y = Math.log(maxFrequency / frequency) / Math.log(maxFrequency / minFrequency);
        int row = Math.max(0, Math.min(data.getBinCount() - 1, (int) (y * data.getBinCount())));
        return (double) data.getDecibel(frame, data.getBinCount() - 1 - row);
    }

    private void drawPatch(Graphics2D graphics, Patch patch, BufferedImage rendered, double duration,
                           double width, double height) {
        double x0 = patch.region.startTime / duration * width;
        double x1 = patch.region.endTime / duration * width;
        double logRange = Math.log(maxFrequency / minFrequency);
        double y0 = Math.log(maxFrequency / patch.region.maxFrequency) / logRange * height;
        double y1 = Math.log(maxFrequency / patch.region.minFrequency) / logRange * height;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.clip(new java.awt.geom.Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0));
            AffineTransform transform = new AffineTransform();
            transform.translate(patch.firstTime / duration * width, y0);
            transform.scale(patch.frameStep / duration * width, (y1 - y0) / rendered.getHeight());
            g.drawImage(rendered, transform, null);
        } finally {
            g.dispose();
        }
    }

    public void forEachVisibleMagnitude(DoubleConsumer consumer) {
        if (logSpectrogram != null)
            visitVisible(logSpectrogram, null, 0, consumer);
        for (int i = 0; i < patches.size(); ++i)
            if (patches.get(i).data != null)
                visitVisible(patches.get(i).data, patches.get(i).region, i + 1, consumer);
    }

    private void visitVisible(LogSpectrogram data, SpectrogramRegion region, int firstOverlay, DoubleConsumer consumer) {
        for (int bin = 0; bin < data.getBinCount(); ++bin) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException();
            double frequency = data.getFrequency(bin);
            for (int frame = 0; frame < data.getFrameCount(); ++frame) {
                double time = data.getTime(frame);
                if (region != null && !region.contains(time, frequency))
                    continue;
                boolean covered = false;
                for (int i = firstOverlay; i < patches.size(); ++i)
                    if (patches.get(i).region.contains(time, frequency)) {
                        covered = true;
                        break;
                    }
                if (!covered)
                    consumer.accept(data.getDecibel(frame, bin));
            }
        }
    }

    public String getLegacyWindowFunction() {
        return legacyWindowFunction;
    }

    public int getStartOffsetSamples() {
        return startOffsetSamples;
    }

    public float getMinFrequency() {
        return this.minFrequency;
    }

    public float getMaxFrequency() {
        return this.maxFrequency;
    }

    public File getFile() {
        return this.file;
    }

    public void setFile(File file) {
        this.file = file;
    }

    private File regionFile(int index) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return new File(file.getParentFile(), (dot < 0 ? name : name.substring(0, dot)) + "-region-" + index + ".png");
    }

    private File dataFile() {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return new File(file.getParentFile(), (dot < 0 ? name : name.substring(0, dot)) + "-spectrogram.xml");
    }

    public void writeImages() throws IOException {
        SpectrogramImage image = hasPendingDisplayRender() && logSpectrogram != null
                ? withDisplaySettings(displaySettings) : this;
        if (!ImageIO.write(image, "png", file))
            throw new IOException("No PNG writer available");
        for (int i = 0; i < image.patches.size(); ++i)
            if (!ImageIO.write(image.patches.get(i).rendered, "png", regionFile(i)))
                throw new IOException("Could not write spectrogram region image");
        if (hasStoredData())
            SpectrogramDataXml.write(dataFile(), toXml(file.toPath().toAbsolutePath().getParent()),
                    logSpectrogram, patches, timeExtent);
    }

    private boolean hasStoredData() {
        if (logSpectrogram != null)
            return true;
        for (Patch patch : patches)
            if (patch.data != null)
                return true;
        return false;
    }

    /**
     * generate the XML data for storing the project in an .mpr file
     * @param projectPath
     * @return
     */
    public Element toXml(Path projectPath) {
        Element spectrogram = new Element("spectrogram");

        if (this.analysisWindow != null) {
            spectrogram.addAttribute(new Attribute("analysisWindow", this.analysisWindow.name()));
            spectrogram.addAttribute(new Attribute("shortWindowScale", Double.toString(this.shortWindowScale)));
            spectrogram.addAttribute(new Attribute("longWindowScale", Double.toString(this.longWindowScale)));
        } else if (this.legacyWindowFunction != null) {
            spectrogram.addAttribute(new Attribute("windowFunction", this.legacyWindowFunction));
        }
        spectrogram.addAttribute(new Attribute("hopSize", "" + this.hopSize));
        if (this.binsPerSecond > 0)
            spectrogram.addAttribute(new Attribute("binsPerSecond", Integer.toString(this.binsPerSecond)));
        if (this.sampleRate > 0)
            spectrogram.addAttribute(new Attribute("sampleRate", Double.toString(this.sampleRate)));
        spectrogram.addAttribute(new Attribute("minFrequency", "" + this.minFrequency));
        spectrogram.addAttribute(new Attribute("maxFrequency", "" + this.maxFrequency));
        spectrogram.addAttribute(new Attribute("binsPerSemitone", "" + this.binsPerSemitone));
        spectrogram.addAttribute(new Attribute("normalize", "" + this.normalize));
        spectrogram.addAttribute(new Attribute("palette", this.displaySettings.palette.name()));
        spectrogram.addAttribute(new Attribute("lowestDecibel", Float.toString(this.displaySettings.lowestDecibel)));
        spectrogram.addAttribute(new Attribute("highestDecibel", Float.toString(this.displaySettings.highestDecibel)));
        spectrogram.addAttribute(new Attribute("midRemap", Float.toString(this.displaySettings.midRemap)));
        spectrogram.addAttribute(new Attribute("file", projectPath.relativize(this.file.toPath()).toString()));
        if (hasStoredData())
            spectrogram.addAttribute(new Attribute("dataFile", projectPath.relativize(dataFile().toPath()).toString()));
        for (int i = 0; i < patches.size(); ++i) {
            Patch patch = patches.get(i);
            Element area = new Element("region");
            area.addAttribute(new Attribute("file", projectPath.relativize(regionFile(i).toPath()).toString()));
            area.addAttribute(new Attribute("startTime", Double.toString(patch.region.startTime)));
            area.addAttribute(new Attribute("endTime", Double.toString(patch.region.endTime)));
            area.addAttribute(new Attribute("minFrequency", Double.toString(patch.region.minFrequency)));
            area.addAttribute(new Attribute("maxFrequency", Double.toString(patch.region.maxFrequency)));
            area.addAttribute(new Attribute("firstTime", Double.toString(patch.firstTime)));
            area.addAttribute(new Attribute("frameStep", Double.toString(patch.frameStep)));
            spectrogram.appendChild(area);
        }

        return spectrogram;
    }

    /**
     * factory to create SpectrogramImage from the corresponding entry in an .mpr file
     * @param projectAudioData
     * @param projectBasePath
     * @return
     */
    protected static SpectrogramImage createSpectrogramImage(Element projectAudioData, String projectBasePath) {
        Element spectrogramData = projectAudioData.getFirstChildElement("spectrogram");
        if (spectrogramData == null)
            return null;

        String dataFile = spectrogramData.getAttributeValue("dataFile");
        if (dataFile != null) {
            try {
                return SpectrogramDataXml.read(new File(Tools.uniformPath(projectBasePath + dataFile)),
                        new File(Tools.uniformPath(projectBasePath + spectrogramData.getAttributeValue("file"))),
                        spectrogramData);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException("Could not load spectrogram data: " + dataFile, e);
            }
        }

        File imageFile = new File(Tools.uniformPath(projectBasePath + spectrogramData.getAttributeValue("file")));
        if (!imageFile.exists())
            return null;

        BufferedImage image = null;
        try {
            image = ImageIO.read(imageFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
        if (image == null) {
            System.out.println("DEBUG");
            return null;
        }

        int hopSize = Integer.parseInt(spectrogramData.getAttributeValue("hopSize"));
        float minFrequency = Float.parseFloat(spectrogramData.getAttributeValue("minFrequency"));
        float maxFrequency = Float.parseFloat(spectrogramData.getAttributeValue("maxFrequency"));
        int binsPerSemitone = Integer.parseInt(spectrogramData.getAttributeValue("binsPerSemitone"));
        boolean normalize = Boolean.parseBoolean(spectrogramData.getAttributeValue("normalize"));

        String analysisWindow = spectrogramData.getAttributeValue("analysisWindow");
        if (analysisWindow != null) {
            SpectrogramImage specImg = new SpectrogramImage(image, null, 0,
                    Type.valueOf(analysisWindow), storedBinsPerSecond(spectrogramData), hopSize,
                    minFrequency, maxFrequency,
                    binsPerSemitone, Double.parseDouble(spectrogramData.getAttributeValue("shortWindowScale")),
                    Double.parseDouble(spectrogramData.getAttributeValue("longWindowScale")), normalize);
            specImg.setFile(imageFile);
            specImg.loadRegions(spectrogramData, projectBasePath);
            specImg.displaySettings = displaySettingsFromXml(spectrogramData);
            specImg.renderedDisplaySettings = specImg.displaySettings;
            return specImg;
        }

        String windowFunctionString = spectrogramData.getAttributeValue("windowFunction");
        SpectrogramImage specImg = new SpectrogramImage(image, windowFunctionString,
                legacyStartOffset(windowFunctionString), null, storedBinsPerSecond(spectrogramData),
                hopSize, minFrequency, maxFrequency,
                binsPerSemitone, Double.NaN, Double.NaN, normalize);
        specImg.setFile(imageFile);
        specImg.loadRegions(spectrogramData, projectBasePath);
        specImg.displaySettings = displaySettingsFromXml(spectrogramData);
        specImg.renderedDisplaySettings = specImg.displaySettings;
        return specImg;
    }

    private static int storedBinsPerSecond(Element metadata) {
        String value = metadata.getAttributeValue("binsPerSecond");
        return value == null ? 0 : Integer.parseInt(value);
    }

    private static int legacyStartOffset(String windowFunction) {
        if (windowFunction == null)
            return 0;
        int equals = windowFunction.lastIndexOf('=');
        int end = windowFunction.indexOf('}', equals + 1);
        if (equals < 0 || end < 0)
            return 0;
        try {
            int length = Integer.parseInt(windowFunction.substring(equals + 1, end));
            return length > 0 ? length / 2 : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static SpectrogramDisplaySettings displaySettingsFromXml(Element metadata) {
        if (metadata.getAttribute("palette") == null)
            return SpectrogramDisplaySettings.defaults();
        return new SpectrogramDisplaySettings(
                SpectrogramDisplaySettings.Palette.valueOf(metadata.getAttributeValue("palette")),
                Float.parseFloat(metadata.getAttributeValue("lowestDecibel")),
                Float.parseFloat(metadata.getAttributeValue("highestDecibel")),
                Float.parseFloat(metadata.getAttributeValue("midRemap")));
    }

    private void loadRegions(Element settings, String projectBasePath) {
        nu.xom.Elements areas = settings.getChildElements("region");
        for (int i = 0; i < areas.size(); ++i) {
            Element area = areas.get(i);
            File imageFile = new File(Tools.uniformPath(projectBasePath + area.getAttributeValue("file")));
            try {
                BufferedImage rendered = ImageIO.read(imageFile);
                if (rendered == null)
                    throw new IOException("Unsupported spectrogram region image: " + imageFile);
                SpectrogramRegion region = new SpectrogramRegion(
                        Double.parseDouble(area.getAttributeValue("startTime")),
                        Double.parseDouble(area.getAttributeValue("endTime")),
                        Double.parseDouble(area.getAttributeValue("minFrequency")),
                        Double.parseDouble(area.getAttributeValue("maxFrequency")));
                patches.add(new Patch(null, region, rendered,
                        Double.parseDouble(area.getAttributeValue("firstTime")),
                        Double.parseDouble(area.getAttributeValue("frameStep")), null, 0, 0,
                        Double.NaN, Double.NaN, Double.NaN));
            } catch (IOException e) {
                // The composite PNG still contains this area at the original display resolution.
                e.printStackTrace();
            }
        }
    }

    static SpectrogramImage fromStored(Element metadata, LogSpectrogram data, File imageFile,
                                       ArrayList<Patch> patches, double timeExtent) {
        if (data == null) {
            Element audio = new Element("audio");
            Element imageMetadata = (Element) metadata.copy();
            if (imageMetadata.getAttribute("dataFile") != null)
                imageMetadata.removeAttribute(imageMetadata.getAttribute("dataFile"));
            audio.appendChild(imageMetadata);
            SpectrogramImage image = createSpectrogramImage(audio, imageFile.getAbsoluteFile().getParent() + File.separator);
            if (image == null)
                throw new IllegalArgumentException("Legacy spectrogram image is missing: " + imageFile);
            image.timeExtent = timeExtent;
            for (Patch patch : patches)
                image.patches.add(new Patch(patch.data, patch.region,
                        patch.data == null ? patch.rendered : image.displaySettings.render(patch.data),
                        patch.firstTime, patch.frameStep, patch.window, patch.hopSize, patch.binsPerSemitone,
                        patch.shortWindowScale, patch.longWindowScale, patch.sampleRate));
            return image;
        }
        SpectrogramImage image = new SpectrogramImage(data,
                Type.valueOf(metadata.getAttributeValue("analysisWindow")),
                storedBinsPerSecond(metadata),
                Integer.parseInt(metadata.getAttributeValue("hopSize")),
                Float.parseFloat(metadata.getAttributeValue("minFrequency")),
                Float.parseFloat(metadata.getAttributeValue("maxFrequency")),
                Integer.parseInt(metadata.getAttributeValue("binsPerSemitone")),
                Double.parseDouble(metadata.getAttributeValue("shortWindowScale")),
                Double.parseDouble(metadata.getAttributeValue("longWindowScale")),
                Boolean.parseBoolean(metadata.getAttributeValue("normalize")));
        image.file = imageFile;
        image.timeExtent = timeExtent;
        if (metadata.getAttributeValue("sampleRate") != null)
            image.sampleRate = Double.parseDouble(metadata.getAttributeValue("sampleRate"));
        image.patches.addAll(patches);
        SpectrogramDisplaySettings settings = displaySettingsFromXml(metadata);
        return image.withDisplaySettings(settings);
    }
}
