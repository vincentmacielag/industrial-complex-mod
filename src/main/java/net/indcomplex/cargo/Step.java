package net.indcomplex.cargo;

/** POSITION = paid empty leg to the start. RETURN = empty leg home after a one-off trip, or the way back after Turn back.
 *  WAIT = stands still, costs nothing, the job's status sentence says what it waits for. */
public enum Step { POSITION, LOAD, TRAVEL, UNLOAD, SETTLE, RETURN, WAIT, DONE }
