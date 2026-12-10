package mpmToolbox.projectData.audio;

import com.sun.media.sound.InvalidDataException;
import murs.spectrogram.Window.Type;
import murs.MultiResolutionConstantQSpectrogram;
import murs.spectrogram.SpectrogramProgress;
import meico.mei.Helper;
import meico.msm.Msm;
import meico.supplementary.KeyValue;
import mpmToolbox.projectData.alignment.Alignment;
import mpmToolbox.projectData.alignment.Note;
import mpmToolbox.supplementary.Tools;
import nu.xom.Attribute;
import nu.xom.Element;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.UnsupportedAudioFileException;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;

/**
 * This class represents audio data in an MPM Toolbox project. It extends meico's Audio class and adds some more
 * elaborate waveform and spectrogram image provider functionality. It also adds alignment data.
 * @author Axel Berndt
 */
public class Audio extends meico.audio.Audio {
    protected final ArrayList<double[]> waveforms;                      // contains the waveform data for each audio channel as doubles in [-1.0, 1.0]
    protected final ArrayList<PeakList> peakList = new ArrayList<>();   // for each channel, the list of minima and maxima in the waveform is used to accelerate waveform image rendering
    private WaveformImage waveformImage = null;                         // the waveform image of this audio data
    private SpectrogramImage spectrogramImage = null;                   // the visualization of the above spectrogram
    private Alignment alignment;                                        // audio to MSM alignment

    /**
     * constructor; use this one to load and decode MP3 files
     *
     * @param file
     * @param msm the Msm instance to be aligned with this Audio object
     * @throws IOException
     * @throws UnsupportedAudioFileException
     */
    public Audio(File file, Msm msm) throws IOException, UnsupportedAudioFileException {
        super(file);

        this.waveforms = convertByteArray2DoubleArray(this.getAudio(), this.getFormat());
        for (double[] chan : this.waveforms)
            this.peakList.add(new PeakList(chan));

        this.initAlignment(msm);
    }

    /**
     * constructor; use it to instantiate from an AudioInputStream
     * @param inputStream
     * @param msm
     * @throws InvalidDataException
     */
    public Audio(AudioInputStream inputStream, Msm msm) throws InvalidDataException {
        super(inputStream);

        this.waveforms = convertByteArray2DoubleArray(this.getAudio(), this.getFormat());
        for (double[] chan : this.waveforms)
            this.peakList.add(new PeakList(chan));

        this.initAlignment(msm);
    }

    /**
     * constructor; use this one when loading a new MPM Toolbox project
     * @param projectAudioData
     * @param projectBasePath
     * @param msm
     * @throws IOException
     * @throws UnsupportedAudioFileException
     */
    public Audio(Element projectAudioData, String projectBasePath, Msm msm) throws IOException, UnsupportedAudioFileException {
        super(new File(Tools.uniformPath(projectBasePath + projectAudioData.getAttributeValue("file"))));

        // initialize waveform visualization
        this.waveforms = convertByteArray2DoubleArray(this.getAudio(), this.getFormat());
        for (double[] chan : this.waveforms)
            this.peakList.add(new PeakList(chan));

        // initialize spectrogram data
        this.spectrogramImage = SpectrogramImage.createSpectrogramImage(projectAudioData, projectBasePath);

        // initialize alignment data
        Element alignmentData = projectAudioData.getFirstChildElement("alignment");
        this.alignment = new Alignment(msm, alignmentData);
        if (alignmentData == null) {     // if we had no alignment data from the project file, an initial alignment was generated with a default tempo that will potentially not fit the audio length
            this.initAlignment(msm);
        }
    }

    /**
     * generate a project data XML element
     * @param projectPath generate it this way: Paths.get(projectFile.getParent())
     * @return
     */
    public Element toXml(Path projectPath) {
        Element out = new Element("audio");

        // store link to audio file
        out.addAttribute(new Attribute("file", projectPath.relativize(this.getFile().toPath()).toString()));

        if (this.getSpectrogramImage() != null) {
            try {
                this.getSpectrogramImage().writeImages();
                out.appendChild(this.getSpectrogramImage().toXml(projectPath));
            } catch (IOException e) {
                throw new UncheckedIOException("Could not save spectrogram data", e);
            }
        }

        // store alignment data
        out.appendChild(this.alignment.toXml());

        return out;
    }

    /**
     * access this audio's alignment data
     * @return
     */
    public Alignment getAlignment() {
        return this.alignment;
    }

    /**
     * import an alignment and replace the current alignment
     * @param alignment
     */
    public void setAlignment(Alignment alignment) {
        this.alignment = alignment;
    }

    /**
     * initialize or reset the alignment data for this Audio object
     * @param msm the Msm instance to be aligned with this Audio object
     */
    public void initAlignment(Msm msm) {
        if (this.alignment == null)
            this.alignment = new Alignment(msm, null);

        Note firstNote = this.alignment.getFirstNote();
        if (firstNote != null) {
            firstNote.setFixed(true);
        }

        this.alignment.scaleOverallTiming(((double) this.getNumberOfSamples() / this.getFrameRate()) * 1000.0);    // scale the initial alignment to the milliseconds length of the audio; so all notes are visible and in a good starting position
    }

    /**
     * a getter for the waveform data
     * @return an ArrayList where each element is the waveform of one channel
     */
    public ArrayList<double[]> getWaveforms() {
        return this.waveforms;
    }

    /**
     * Get the number of samples in the first channel.
     * It is assumed that all other channel have the same number of samples.
     * @return
     */
    public int getNumberOfSamples() {
        return this.waveforms.get(0).length;
    }

    /**
     * produces a BufferedImage of the waveform
     * @param channelNumber
     * @param leftmostSample
     * @param rightmostSample
     * @param width
     * @param height
     * @return true if image has changed
     */
    public boolean computeWaveformImage(int channelNumber, int leftmostSample, int rightmostSample, int width, int height) {
        // the below lines are obsolete because of the later exception handling
//        if ((height <= 0) || (width <= 0)) {
//            this.waveformImage = null;
//            return true;
//        }

        // if the arguments are equal to those from the last rendering, we do not need to render a new waveform image
        if ((this.waveformImage != null)
                && (this.waveformImage.getWidth() == width)
                && (this.waveformImage.getHeight() == height)
                && this.waveformImage.sameMetrics(channelNumber, leftmostSample, rightmostSample))
            return false;                                                                   // nothing changed

        // update the waveform image
        if (channelNumber >= 0) {                                                           // one specific Waveform/channel should be rendered
            try {
//                this.waveformImage = new WaveformImage(convertWaveform2Image(this.waveforms.get(channelNumber), leftmostSample, rightmostSample, width, height), channelNumber, leftmostSample, rightmostSample);
                this.waveformImage = new WaveformImage(this.convertWaveform2Image(channelNumber, leftmostSample, rightmostSample, width, height), channelNumber, leftmostSample, rightmostSample);
            } catch (ArrayIndexOutOfBoundsException | IllegalArgumentException e) {
                e.printStackTrace();
                this.waveformImage = null;
                return true;
            }
        } else {                                                                                // all channels should be rendered into one image
            ArrayList<BufferedImage> channels = new ArrayList<>();                              // this will hold a BufferedImage for each single channel
            int heightSubdivision = (int) Math.floor((float) height / this.waveforms.size());   // the pixel height of the sub-images

            // make a horizontal slice of the image for each channel
            for (int chan = 0; chan < this.waveforms.size(); ++chan) {
                try {
//                    BufferedImage img = convertWaveform2Image(this.waveforms.get(chan), leftmostSample, rightmostSample, width, heightSubdivision);  // draw the waveform to the image
                    BufferedImage img = this.convertWaveform2Image(chan, leftmostSample, rightmostSample, width, heightSubdivision);  // draw the waveform to the image
                    channels.add(img);
                } catch (ArrayIndexOutOfBoundsException | IllegalArgumentException e) {
//                    e.printStackTrace();
                    this.waveformImage = null;
                    return true;
                }
            }

            // write the waveform images into this.waveformImage
            this.waveformImage = new WaveformImage(width, height, BufferedImage.TYPE_INT_RGB, channelNumber, leftmostSample, rightmostSample);  // we start with an empty image, all black
            for (int channelNum = 0; channelNum < channels.size(); ++channelNum) {
                BufferedImage img = channels.get(channelNum);
                int yOffset = channelNum * heightSubdivision;                                   // the y pixel offset when writing the waveform into this.waveformImage
                for (int y = 0; y < img.getHeight(); ++y) {                                     // for each pixel row
                    for (int x = 0; x < img.getWidth(); ++x) {                                  // go through each pixel
                        this.waveformImage.setRGB(x, y + yOffset, img.getRGB(x, y));            // set the pixel color
                    }
                }
            }
        }

        return true;
    }

    /**
     * Make a waveform image from the input audio data. This is an optimized version of the same method in meico.audio.Audio.
     * @param channelNumber the audio channel to be rendered
     * @param leftmostSample where in the audio data should we start
     * @param rightmostSample where in the audio will we end
     * @param width the width of the image in pixels
     * @param height the height of the image in pixels
     * @return the waveform image or null
     * @throws ArrayIndexOutOfBoundsException
     */
    public BufferedImage convertWaveform2Image(int channelNumber, int leftmostSample, int rightmostSample, int width, int height) throws ArrayIndexOutOfBoundsException {
        double[] sampleArray = this.waveforms.get(channelNumber);           // the waveform of this channel
        double numSamples = rightmostSample + 1 - leftmostSample;           // how many samples are to be displayed in the panel frame
        double samplesPerPixelColumn = numSamples / width;                  // how many samples are rendered into one pixel
        double[][] maxValues = new double[width][2];                        // this array collects the max and min values at each pixel column

        PeakList peaks = this.peakList.get(channelNumber);                              // the peak list of this channel
        KeyValue<Integer, Integer> firstPeak = peaks.ceilingEntry(leftmostSample + 1);  // quick search for the first entry in the peaks list after leftmostSample and before rightmostSample
        int peakIndex = (firstPeak == null) ? peaks.size() : firstPeak.getKey();        // the index of the first peak where we will later start checking for min and max values

        BufferedImage waveform = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);  // we start with an empty image, all black
        double yTranslationFactor = -0.5 * waveform.getHeight();                                // this value is needed several times to scale and translate the sample values (in [-1.0, 1.0]) to vertical pixel coordinates (in [waveform.getHeight(), 0])

        double[] sampleSlice = new double[] {leftmostSample, leftmostSample + samplesPerPixelColumn};   // the sample indices for the slice to be rendered into the next pixel column
        for (int x = 0; x < width; ++x) {                                   // for each pixel column
            // get integer sample indices of the slice to be rendered
            int s2 = Math.min((int) Math.floor(sampleSlice[1]), rightmostSample);
            int s1 = Math.min((int) Math.ceil(sampleSlice[0]), s2);

            if (s1 == s2) {                                                 // if we have to look into one precise sample
                double value = sampleArray[s1];                             // we read its value
                if (value > 0.0)
                    maxValues[x][0] = value;
                else
                    maxValues[x][1] = value;
            } else {                                                        // if we have to consider more than one sample, collect all peaks int [s1, s2] and check against the values at s1 and s2
                // check first sample in the slice
                double v = sampleArray[s1];
                if (maxValues[x][0] < v)
                    maxValues[x][0] = v;
                else if (maxValues[x][1] > v)
                    maxValues[x][1] = v;

                // check the peaks
                for (; (peakIndex < peaks.size()) && (peaks.get(peakIndex) < s2); ++peakIndex) {
                    if (peaks.get(peakIndex) <= s1)
                        continue;
                    v = sampleArray[peaks.get(peakIndex)];
                    if (maxValues[x][0] < v)
                        maxValues[x][0] = v;
                    else if (maxValues[x][1] > v)
                        maxValues[x][1] = v;
                }

                // check last sample in the slice
                v = sampleArray[s2];
                if (maxValues[x][0] < v)
                    maxValues[x][0] = v;
                else if (maxValues[x][1] > v)
                    maxValues[x][1] = v;
            }

            // draw the amplitude line of the waveform in the BufferedImage instance
            int yPositive = (int) Math.round((maxValues[x][0] * yTranslationFactor) - yTranslationFactor);
            int yNegative = (int) Math.round((maxValues[x][1] * yTranslationFactor) - yTranslationFactor);
            waveform.setRGB(x, yPositive, Color.DARK_GRAY.getRGB());        // draw a dark gray center line
            for (int y = yPositive; y < yNegative; ++y)
                waveform.setRGB(x, y, Color.WHITE.getRGB());

            // update limits for the next sample slice
            sampleSlice[0] = sampleSlice[1];
            sampleSlice[1] += samplesPerPixelColumn;
        }

        return waveform;
    }

    /**
     * getter for the waveform image
     * @return
     */
    public WaveformImage getWaveformImage() {
        return this.waveformImage;
    }

    /**
     * Computes and renders the multiresolution constant-Q spectrogram. It can take some time.
     * @param window
     * @param binsPerSecond requested number of time frames per second
     * @param minFrequency
     * @param maxFrequency
     * @param binsPerSemitone
     * @param shortWindowScale
     * @param longWindowScale
     * @param normalize
     * @param progress progress and row callbacks for the analysis
     * @return true if image has changed
     */
    public boolean computeSpectrogram(Type window, int binsPerSecond, float minFrequency,
                                      float maxFrequency, int binsPerSemitone, double shortWindowScale,
                                      double longWindowScale, boolean normalize, SpectrogramProgress progress) throws IOException {
        int hopSize = hopSizeForBinsPerSecond(getSampleRate(), binsPerSecond);
        // if the arguments are equal to those from the last time, we do not need to compute a new spectrogram
        if ((this.spectrogramImage != null)
                && this.spectrogramImage.getLogSpectrogram() != null
                && this.spectrogramImage.sameMetrics(window, binsPerSecond, hopSize, minFrequency, maxFrequency,
                binsPerSemitone, shortWindowScale, longWindowScale)
                && (this.spectrogramImage.normalize == normalize || this.spectrogramImage.getLogSpectrogram() != null)) {

            // if the normalization flag changed we can reuse the spectrogram and need to rerender the image
            if (this.spectrogramImage.normalize != normalize) {
                this.spectrogramImage = new SpectrogramImage(this.spectrogramImage.getLogSpectrogram(), window,
                        binsPerSecond, hopSize, minFrequency, maxFrequency, binsPerSemitone, shortWindowScale,
                        longWindowScale, normalize);
                String absoluteImageFilePath = Helper.getFilenameWithoutExtension(this.getFile().getAbsolutePath()) + ".png";
                this.spectrogramImage.setFile(new File(absoluteImageFilePath));
            }

            return false;
        }

        MultiResolutionConstantQSpectrogram spectrogram = MultiResolutionConstantQSpectrogram.compute(
                this.getMonoAnalysisSamples(), getSampleRate(), binsPerSecond, minFrequency, maxFrequency,
                binsPerSemitone, Math.max(1, Runtime.getRuntime().availableProcessors() - 1), window,
                shortWindowScale, longWindowScale, true, false, progress);

        if (Thread.currentThread().isInterrupted())
            return false;
        SpectrogramImage image = new SpectrogramImage(spectrogram, window, binsPerSecond, hopSize, minFrequency,
                maxFrequency, binsPerSemitone, shortWindowScale, longWindowScale, normalize);
        image.setSampleRate(getSampleRate());
        image.retainingHigherResolutionRegions(this.spectrogramImage,
                getNumberOfSamples() / (double) getSampleRate());
        if (Thread.currentThread().isInterrupted())
            return false;
        String absoluteImageFilePath = Helper.getFilenameWithoutExtension(this.getFile().getAbsolutePath()) + ".png";
        image.setFile(new File(absoluteImageFilePath));
        this.spectrogramImage = image;
        return true;
    }

    /**
     * getter for the spectrogram image
     * @return
     */
    public SpectrogramImage getSpectrogramImage() {
        return this.spectrogramImage;
    }

    public SpectrogramImage computeSpectrogramRegion(Type window, int binsPerSecond, int binsPerSemitone,
                                                     double shortScale, double longScale,
                                                     SpectrogramProgress progress, SpectrogramRegion region,
                                                     SpectrogramImage original) throws IOException {
        double sampleRate = getSampleRate();
        int hopSize = hopSizeForBinsPerSecond(sampleRate, binsPerSecond);
        int fullFrames = (int) ((getNumberOfSamples() + hopSize - 1) / hopSize);
        int first = Math.max(0, (int) Math.ceil(region.startTime * sampleRate / hopSize));
        int end = Math.min(fullFrames, (int) Math.ceil(region.endTime * sampleRate / hopSize));
        if (first >= end)
            throw new IllegalArgumentException("Selected time range contains no frames at this frame rate");
        MultiResolutionConstantQSpectrogram data = MultiResolutionConstantQSpectrogram.computeFrames(
                this.getMonoAnalysisSamples(), sampleRate, binsPerSecond, region.minFrequency, region.maxFrequency, binsPerSemitone,
                Math.max(1, Runtime.getRuntime().availableProcessors()), window, shortScale, longScale,
                true, false, first, end, progress);
        if (Thread.currentThread().isInterrupted())
            throw new java.util.concurrent.CancellationException();
        return original.withRegion(data, region, hopSize, sampleRate, getNumberOfSamples(),
                window, binsPerSemitone, shortScale, longScale);
    }

    public void setSpectrogramImage(SpectrogramImage image) {
        this.spectrogramImage = image;
    }

    private double[] getMonoAnalysisSamples() {
        byte[] pcm;
        AudioFormat format;
        synchronized (this) {
            pcm = this.getAudio().clone();
            format = this.getFormat();
        }
        if (format == null || !AudioFormat.Encoding.PCM_SIGNED.equals(format.getEncoding())
                || format.getSampleSizeInBits() != 16 || format.isBigEndian()
                || format.getChannels() < 1 || format.getFrameSize() != 2 * format.getChannels()
                || pcm.length % format.getFrameSize() != 0)
            throw new IllegalArgumentException("Spectral analysis requires complete, signed 16-bit little-endian PCM frames");

        ArrayList<double[]> channels = convertByteArray2DoubleArray(pcm, format);
        double[] mono = new double[channels.get(0).length];
        for (double[] channel : channels) {
            for (int i = 0; i < mono.length; ++i)
                mono[i] += channel[i] / channels.size();
        }
        return mono;
    }

    static int hopSizeForBinsPerSecond(double sampleRate, int binsPerSecond) {
        double hopSize = sampleRate / binsPerSecond;
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0 || binsPerSecond <= 0
                || hopSize < 1.0 || hopSize > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid sample rate or frames per second");
        return (int) hopSize;
    }
}
