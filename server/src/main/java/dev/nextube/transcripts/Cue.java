package dev.nextube.transcripts;

/** One line of speech with its time span in seconds. */
public record Cue(double start, double end, String text) {
}
