package dev.nextube.storage;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;

/** Refuses new jobs when a visitor's folder, or the whole disk area, is already full. */
public final class StorageQuota {

    /**
     * @param maxOwnerBytes one visitor's files; 0 or less means no limit
     * @param maxTotalBytes all visitors' files; 0 or less means no limit
     */
    public record Limits(long maxOwnerBytes, long maxTotalBytes) {
    }

    private final JobStorage storage;
    private final Limits limits;

    public StorageQuota(JobStorage storage, Limits limits) {
        this.storage = storage;
        this.limits = limits;
    }

    /** @throws NextubeException {@link ReasonCode#LIMIT_REACHED} when there is no room for another job */
    public void checkRoom(String ownerKey) {
        if (limits.maxOwnerBytes() > 0 && storage.ownerBytes(ownerKey) >= limits.maxOwnerBytes()) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED,
                    "Your storage is full. Delete finished downloads you no longer need, then try again.");
        }
        if (limits.maxTotalBytes() > 0 && storage.totalBytes() >= limits.maxTotalBytes()) {
            throw new NextubeException(ReasonCode.LIMIT_REACHED,
                    "The server is out of space right now. Please try again later.");
        }
    }
}
