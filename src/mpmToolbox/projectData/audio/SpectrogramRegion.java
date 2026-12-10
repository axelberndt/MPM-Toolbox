package mpmToolbox.projectData.audio;

/** Half-open time interval in seconds and a logarithmic frequency interval in Hz. */
public final class SpectrogramRegion {
    public final double startTime;
    public final double endTime;
    public final double minFrequency;
    public final double maxFrequency;

    public SpectrogramRegion(double startTime, double endTime, double minFrequency, double maxFrequency) {
        if (!Double.isFinite(startTime) || !Double.isFinite(endTime) || startTime < 0 || startTime >= endTime
                || !Double.isFinite(minFrequency) || !Double.isFinite(maxFrequency)
                || minFrequency <= 0 || minFrequency >= maxFrequency)
            throw new IllegalArgumentException("Invalid spectrogram selection");
        this.startTime = startTime;
        this.endTime = endTime;
        this.minFrequency = minFrequency;
        this.maxFrequency = maxFrequency;
    }

    public boolean contains(double time, double frequency) {
        return time >= startTime && time < endTime && frequency >= minFrequency && frequency <= maxFrequency;
    }
}
