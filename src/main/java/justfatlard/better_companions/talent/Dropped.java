package justfatlard.better_companions.talent;

/** An item that knows when it fell. */
public interface Dropped {
	/** Since before the server started, or the land was last put away. */
	long LONG_AGO = -1_000_000L;

	long betterCompanions$droppedAt();
}
