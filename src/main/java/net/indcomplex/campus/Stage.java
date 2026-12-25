package net.indcomplex.campus;

public enum Stage {
    SURVEY("survey and clearing"), LEVEL("levelling"), ROADS("roads, parking and power yard"), FOUNDATIONS("foundations"), BUILDINGS("buildings"), FENCE("fence, gates, lights and signs");
    public final String label;
    Stage(String label) { this.label = label; }
}
