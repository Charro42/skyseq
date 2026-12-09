package dev.skyseq;

/** One row of the Garden table: a crop name and the plot you farm it on. */
public final class Crop {
    public String name = "";
    /** Plot number, or -1 when not set yet. */
    public int plot = -1;

    public Crop() {
    }

    public Crop(String name, int plot) {
        this.name = name;
        this.plot = plot;
    }
}
