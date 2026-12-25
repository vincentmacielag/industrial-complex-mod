package net.indcomplex.hq.my;

public enum StaffRole {
    MANAGER("Manager", 600, "exec"),
    DRIVER("Driver", 600, "salesperson"),
    COURIER("Courier", 350, "steelworker"),
    TECHNICIAN("Data Center Technician", 350, "electronics_rep"),
    LAUNCH_DIRECTOR("Launch Director", 600, "launch_director"),
    FLIGHT_CONTROLLER("Flight Controller", 600, "exec"),
    PAD_CREW("Pad Crew", 350, "smelter_worker");

    public final String title, skin;
    public final int wage;
    StaffRole(String title, int wage, String skin) { this.title = title; this.wage = wage; this.skin = skin; }
}
