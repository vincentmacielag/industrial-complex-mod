package net.indcomplex.cargo;

/** HAUL: company cargo by truck, yard to the line's ship (port) or the air firm's plane (airport). BRING: own goods by truck
 *  between the Loading Bay and a warehouse. SEA / AIR: company cargo with own ship or plane. TRANSFER: own goods between
 *  warehouses with own ship or plane. CARRIED: own goods with an NPC shipping line or air cargo firm (no vehicle, no crew). */
public enum JobKind { HAUL, BRING, SEA, AIR, TRANSFER, CARRIED }
