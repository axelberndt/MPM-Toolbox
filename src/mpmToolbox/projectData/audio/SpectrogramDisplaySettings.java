package mpmToolbox.projectData.audio;

import murs.spectrogram.LogSpectrogram;
import murs.utils.ColorGradient;
import meico.supplementary.ColorCoding;

import java.awt.image.BufferedImage;
import java.util.concurrent.CancellationException;

/** Immutable display transfer function, independent of the spectral analysis. */
public final class SpectrogramDisplaySettings {
    public enum Palette {
        INFERNO(ColorCoding.INFERNO), MAGMA(ColorCoding.MAGMA), PLASMA(ColorCoding.PLASMA),
        VIRIDIS(ColorCoding.VIRIDIS), CIVIDIS(ColorCoding.CIVIDIS), TWILIGHT(ColorCoding.TWILIGHT),
        TURBO(ColorCoding.TURBO), PAINTER(painterColors());

        private final float[][] colors;

        Palette(float[][] colors) {
            this.colors = colors;
        }

        public ColorCoding createColorCoding() {
            return new ColorCoding(colors);
        }

        private static float[][] painterColors() {
            ColorGradient gradient = ColorGradient.createPainter();
            float[][] colors = new float[101][];
            for (int i = 0; i < colors.length; ++i)
                colors[i] = gradient.getColor(i / 100.0f).getRGBColorComponents(null);
            return colors;
        }
    }

    public final Palette palette;
    public final float lowestDecibel;
    public final float highestDecibel;
    public final float midRemap;

    public SpectrogramDisplaySettings(Palette palette, float lowestDecibel, float highestDecibel, float midRemap) {
        if (palette == null || !Float.isFinite(lowestDecibel) || !Float.isFinite(highestDecibel)
                || lowestDecibel >= highestDecibel || !Float.isFinite(midRemap) || midRemap < 0 || midRemap > 1)
            throw new IllegalArgumentException("Display range must be ordered. Midpoint must be in [0, 1]");
        this.palette = palette;
        this.lowestDecibel = lowestDecibel;
        this.highestDecibel = highestDecibel;
        this.midRemap = midRemap;
    }

    public static SpectrogramDisplaySettings defaults() {
        return new SpectrogramDisplaySettings(Palette.INFERNO, -120, 0, 0.5f);
    }

    public float map(float decibel) {
        float value = Math.max(0, Math.min(1, (decibel - lowestDecibel) / (highestDecibel - lowestDecibel)));
        return value <= 0.5f ? value * 2 * midRemap : midRemap + (value - 0.5f) * 2 * (1 - midRemap);
    }

    public int rgb(float decibel, ColorCoding colors) {
        return decibel <= lowestDecibel ? 0 : colors.getColor(map(decibel)).getRGB();
    }

    public BufferedImage render(LogSpectrogram data) {
        if (!data.isDecibels())
            throw new IllegalArgumentException("Display settings require decibel spectrogram data");
        if (data.getFrameCount() == 0)
            return new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        BufferedImage image = new BufferedImage(data.getFrameCount(), data.getBinCount(), BufferedImage.TYPE_INT_RGB);
        ColorCoding colors = palette.createColorCoding();
        for (int bin = 0; bin < data.getBinCount(); ++bin) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException();
            for (int frame = 0; frame < data.getFrameCount(); ++frame)
                image.setRGB(frame, data.getBinCount() - 1 - bin, rgb(data.getDecibel(frame, bin), colors));
        }
        return image;
    }
}
