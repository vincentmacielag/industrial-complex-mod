package net.indcomplex.cargo;

/** How a vehicle travels. */
public enum Mode {
    TRUCK, SEA, AIR;
    public String crewRole() { return this == TRUCK ? "driver" : this == SEA ? "captain" : "pilot"; }
}
