package net.indcomplex.hq;

public enum Tab {
    ATTENTION("Needs attention"), COMPANIES("Companies"), MONEY("Money"), ORDERS("Orders"), PRODUCTION("Production"),
    ROBOTS("Robots and workers"), POWER("Power"), LAND("Land and building sites"), CARGO("Cargo and hauling"), PHARMA("Pharma"), LAUNCHES("Launches"),
    GROUP("Parent company"),
    DAMAGE("War damage");
    public final String label;
    Tab(String label) { this.label = label; }
}
