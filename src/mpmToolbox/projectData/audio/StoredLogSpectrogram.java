package mpmToolbox.projectData.audio;

import murs.spectrogram.LogSpectrogram;

/** Reconstitutes a logarithmic spectrogram without recomputing the analysis. */
public final class StoredLogSpectrogram extends LogSpectrogram {
    private final double[] times;

    public StoredLogSpectrogram(double[] times, double[] frequencies, float[][] values, boolean decibels) {
        super(1.0, 1, times.length, frequencies, values, decibels);
        this.times = times;
    }

    @Override
    public double getTime(int frame) {
        return times[frame];
    }
}
