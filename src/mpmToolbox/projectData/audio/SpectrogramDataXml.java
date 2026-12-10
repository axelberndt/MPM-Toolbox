package mpmToolbox.projectData.audio;

import murs.spectrogram.LogSpectrogram;
import murs.spectrogram.Window.Type;
import nu.xom.Attribute;
import nu.xom.Builder;
import nu.xom.Document;
import nu.xom.Element;
import nu.xom.Elements;
import nu.xom.NodeFactory;
import nu.xom.Nodes;
import nu.xom.ParsingException;
import nu.xom.Serializer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;

/** XOM storage of the analysis data, with binary values encoded per frequency row. */
final class SpectrogramDataXml {
    private SpectrogramDataXml() { }

    static void write(File file, Element metadata, LogSpectrogram data,
                      ArrayList<SpectrogramImage.Patch> patches, double duration) throws IOException {
        Element root = new Element("spectrogramData");
        attribute(root, "version", "1");
        attribute(root, "duration", duration);
        Element base = new Element("spectrogram");
        for (int i = 0; i < metadata.getAttributeCount(); ++i)
            base.addAttribute((Attribute) metadata.getAttribute(i).copy());
        if (data != null)
            base.appendChild(dataElement(data));
        root.appendChild(base);
        Element areas = new Element("patches");
        root.appendChild(areas);
        for (int i = 0; i < patches.size(); ++i) {
            SpectrogramImage.Patch p = patches.get(i);
            Element patch = new Element("patch");
            attribute(patch, "startTime", p.region.startTime);
            attribute(patch, "endTime", p.region.endTime);
            attribute(patch, "minFrequency", p.region.minFrequency);
            attribute(patch, "maxFrequency", p.region.maxFrequency);
            attribute(patch, "firstTime", p.firstTime);
            attribute(patch, "frameStep", p.frameStep);
            if (p.data == null) {
                attribute(patch, "legacyImage", Integer.toString(i));
            } else {
                if (p.window == null)
                    throw new IOException("Patch analysis window is unavailable");
                attribute(patch, "analysisWindow", p.window.name());
                attribute(patch, "hopSize", Integer.toString(p.hopSize));
                attribute(patch, "binsPerSemitone", Integer.toString(p.binsPerSemitone));
                attribute(patch, "sampleRate", p.sampleRate);
                attribute(patch, "shortWindowScale", p.shortWindowScale);
                attribute(patch, "longWindowScale", p.longWindowScale);
                patch.appendChild(dataElement(p.data));
            }
            areas.appendChild(patch);
        }
        Path target = file.toPath().toAbsolutePath();
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(temporary))) {
                new Serializer(out, "UTF-8").write(new Document(root));
            }
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void attribute(Element e, String name, String value) {
        e.addAttribute(new Attribute(name, value));
    }

    private static void attribute(Element e, String name, double value) {
        attribute(e, name, Double.toString(value));
    }

    private static Element dataElement(LogSpectrogram data) {
        Element element = new Element("data");
        attribute(element, "frames", Integer.toString(data.getFrameCount()));
        attribute(element, "bins", Integer.toString(data.getBinCount()));
        attribute(element, "decibels", Boolean.toString(data.isDecibels()));
        ByteBuffer times = ByteBuffer.allocate(Math.multiplyExact(data.getFrameCount(), 8));
        for (int i = 0; i < data.getFrameCount(); ++i)
            times.putDouble(data.getTime(i));
        appendBytes(element, "times", times.array());
        ByteBuffer frequencies = ByteBuffer.allocate(Math.multiplyExact(data.getBinCount(), 8));
        for (int i = 0; i < data.getBinCount(); ++i)
            frequencies.putDouble(data.getFrequency(i));
        appendBytes(element, "frequencies", frequencies.array());
        for (int bin = 0; bin < data.getBinCount(); ++bin) {
            ByteBuffer row = ByteBuffer.allocate(Math.multiplyExact(data.getFrameCount(), 4));
            for (int frame = 0; frame < data.getFrameCount(); ++frame)
                row.putFloat(data.getValue(frame, bin));
            appendBytes(element, "row", row.array());
        }
        return element;
    }

    private static void appendBytes(Element parent, String name, byte[] bytes) {
        Element element = new Element(name);
        element.appendChild(Base64.getEncoder().encodeToString(bytes));
        parent.appendChild(element);
    }

    static SpectrogramImage read(File file, File imageFile, Element projectMetadata) throws IOException {
        try {
            NodeFactory nodes = new NodeFactory() {
                @Override
                public Nodes makeDocType(String root, String publicId, String systemId) {
                    throw new IllegalArgumentException("Document types are not supported");
                }
            };
            Element root = new Builder(nodes).build(file).getRootElement();
            if (!"spectrogramData".equals(root.getLocalName()) || !"1".equals(root.getAttributeValue("version")))
                throw new IOException("Unsupported spectrogram data format: " + file);
            double duration = number(root, "duration");
            Element metadata = child(root, "spectrogram");
            if (projectMetadata.getAttribute("palette") != null) {
                for (String name : new String[]{"palette", "lowestDecibel", "highestDecibel", "midRemap"}) {
                    Attribute attribute = projectMetadata.getAttribute(name);
                    if (attribute == null)
                        throw new IOException("Missing spectrogram display attribute: " + name);
                    metadata.addAttribute((Attribute) attribute.copy());
                }
            }
            Element baseElement = metadata.getFirstChildElement("data");
            LogSpectrogram base = baseElement == null ? null : readData(baseElement);
            Elements areas = child(root, "patches").getChildElements("patch");
            ArrayList<SpectrogramImage.Patch> patches = new ArrayList<>();
            for (int i = 0; i < areas.size(); ++i) {
                Element m = areas.get(i);
                SpectrogramRegion region = new SpectrogramRegion(number(m, "startTime"), number(m, "endTime"),
                        number(m, "minFrequency"), number(m, "maxFrequency"));
                double first = number(m, "firstTime");
                double step = number(m, "frameStep");
                String legacy = m.getAttributeValue("legacyImage");
                if (legacy != null) {
                    String name = imageFile.getName();
                    int dot = name.lastIndexOf('.');
                    File png = new File(imageFile.getParentFile(),
                            (dot < 0 ? name : name.substring(0, dot)) + "-region-" + Integer.parseInt(legacy) + ".png");
                    BufferedImage rendered = ImageIO.read(png);
                    if (rendered == null)
                        throw new IOException("Invalid legacy patch image: " + png);
                    patches.add(new SpectrogramImage.Patch(null, region, rendered, first, step,
                            null, 0, 0, Double.NaN, Double.NaN, Double.NaN));
                } else {
                    LogSpectrogram patchData = readData(child(m, "data"));
                    patches.add(new SpectrogramImage.Patch(patchData, region,
                            SpectrogramDisplaySettings.defaults().render(patchData), first, step,
                            Type.valueOf(m.getAttributeValue("analysisWindow")),
                            Integer.parseInt(m.getAttributeValue("hopSize")),
                            Integer.parseInt(m.getAttributeValue("binsPerSemitone")),
                            number(m, "shortWindowScale"), number(m, "longWindowScale"), number(m, "sampleRate")));
                }
            }
            return SpectrogramImage.fromStored(metadata, base, imageFile, patches, duration);
        } catch (ParsingException | IllegalArgumentException | NullPointerException | ArithmeticException e) {
            throw new IOException("Invalid spectrogram XML: " + file, e);
        }
    }

    private static LogSpectrogram readData(Element data) throws IOException {
        int frames = Integer.parseInt(data.getAttributeValue("frames"));
        int bins = Integer.parseInt(data.getAttributeValue("bins"));
        if (frames <= 0 || bins <= 0)
            throw new IOException("Invalid spectrogram dimensions");
        String decibels = data.getAttributeValue("decibels");
        if (!"true".equals(decibels) && !"false".equals(decibels))
            throw new IOException("Invalid magnitude unit");
        ByteBuffer timeBytes = bytes(child(data, "times"), Math.multiplyExact(frames, 8));
        double[] times = new double[frames];
        for (int i = 0; i < frames; ++i)
            times[i] = timeBytes.getDouble();
        ByteBuffer frequencyBytes = bytes(child(data, "frequencies"), Math.multiplyExact(bins, 8));
        double[] frequencies = new double[bins];
        for (int i = 0; i < bins; ++i)
            frequencies[i] = frequencyBytes.getDouble();
        Elements rows = data.getChildElements("row");
        if (rows.size() != bins)
            throw new IOException("Invalid spectrogram row count");
        float[][] magnitudes = new float[bins][frames];
        for (int bin = 0; bin < bins; ++bin) {
            ByteBuffer row = bytes(rows.get(bin), Math.multiplyExact(frames, 4));
            for (int frame = 0; frame < frames; ++frame)
                magnitudes[bin][frame] = row.getFloat();
        }
        return new StoredLogSpectrogram(times, frequencies, magnitudes, Boolean.parseBoolean(decibels));
    }

    private static ByteBuffer bytes(Element element, int length) throws IOException {
        byte[] bytes = Base64.getDecoder().decode(element.getValue());
        if (bytes.length != length)
            throw new IOException("Invalid spectrogram data length");
        return ByteBuffer.wrap(bytes);
    }

    private static Element child(Element parent, String name) throws IOException {
        Element child = parent.getFirstChildElement(name);
        if (child == null)
            throw new IOException("Missing spectrogram element: " + name);
        return child;
    }

    private static double number(Element e, String name) {
        return Double.parseDouble(e.getAttributeValue(name));
    }
}
