package justfatlard.better_companions;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/**
 * Getting hold of a companion the server is not currently thinking about.
 *
 * <p>An animal in a chunk nobody is standing in is in no list the game will hand out, so anything
 * that wants one has to name the chunk, ask for it back, and look again each tick until it is.
 * Nothing here waits on one: a wait on the server thread is everybody's pause.
 *
 * <p>Awake is not the same as unpacked. A chunk reaches the world a tick or more before the animals
 * in it do, and asking in between is how a companion that is perfectly fine gets written off as
 * gone - which is why {@link #unpacked} exists and why nothing concludes anything without it.
 */
public final class Waking {
	private Waking() {}

	/** How long a woken chunk is given to hand its animals over. */
	public static final int TICKS = 10;

	/** How much longer a slow one is given before it counts as no answer. */
	public static final int GRACE = 30;

	/**
	 * The hold put on a sleeping companion's chunk. The same shape as the one an ender pearl uses
	 * to land in a dimension nobody is standing in, and for the same reason. It expires on its own
	 * a little after the caller has finished with it, which is the whole point of a timeout rather
	 * than the forced-chunk flag: a server that stops in between must not come back still holding
	 * a chunk somebody whistled at once.
	 */
	private static final TicketType HOLD = new TicketType(TICKS + GRACE + 2L,
		TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE);

	/** Ask for a chunk back, without waiting for it. */
	public static void hold(ServerLevel level, BlockPos where) {
		level.getChunkSource().addTicketWithRadius(HOLD, chunkOf(where), 0);
	}

	/** Whether the chunk at this spot has come back yet; its animals may still be on their way. */
	public static boolean awake(ServerLevel level, BlockPos where) {
		ChunkPos chunk = chunkOf(where);
		return level.getChunkSource().getChunkNow(chunk.x(), chunk.z()) != null;
	}

	/** Whether the chunk is back and its animals with it, so a miss means what it says. Never waits. */
	public static boolean unpacked(ServerLevel level, BlockPos where) {
		return awake(level, where) && level.areEntitiesLoaded(chunkOf(where).pack());
	}

	private static ChunkPos chunkOf(BlockPos where) {
		return new ChunkPos(where.getX() >> 4, where.getZ() >> 4);
	}
}
