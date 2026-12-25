package dev.travis.skygraph;

import java.util.Arrays;

/** Rolling-median filter: hides troll sales without flattening real market moves. */
public final class Outliers {
	private static final int RADIUS = 7;
	private static final double LOW = 0.6, HIGH = 1.7;

	/** @return a copy with outliers (and non-positive values) replaced by NaN. */
	public static double[] filter(double[] in) {
		double[] out = new double[in.length];
		for (int i = 0; i < in.length; i++) {
			double median = median(in, Math.max(0, i - RADIUS), Math.min(in.length, i + RADIUS + 1));
			boolean keep = in[i] > 0 && in[i] >= median * LOW && in[i] <= median * HIGH;
			out[i] = keep ? in[i] : Double.NaN;
		}
		return out;
	}

	private static double median(double[] a, int from, int to) {
		double[] w = Arrays.stream(a, from, to).filter(v -> v > 0).sorted().toArray();
		if (w.length == 0) return 0;
		return (w[(w.length - 1) / 2] + w[w.length / 2]) / 2;
	}
}
