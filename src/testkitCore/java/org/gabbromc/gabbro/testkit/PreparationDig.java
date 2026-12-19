package org.gabbromc.gabbro.testkit;

/**
 * Preparation dig decisions that do not need the game classes.
 * Collision geometry, breakability, an attempted dig, and a confirmed block
 * change are separate facts.
 */
public final class PreparationDig {
    private PreparationDig() {
    }

    public static boolean aheadAllowed(boolean moving) {
        return moving;
    }

    public static boolean jumpableStep(boolean feetBlocking, boolean headBlocking, boolean aboveBlocking) {
        return feetBlocking && !headBlocking && !aboveBlocking;
    }

    public static boolean blockingGeometry(boolean collidable, boolean collisionValid) {
        return collidable && collisionValid;
    }

    public static boolean blocking(boolean collidable, boolean collisionValid, boolean overlapsPlayer) {
        return blockingGeometry(collidable, collisionValid) && overlapsPlayer;
    }

    public static boolean breakable(boolean canCollideCheck, float hardness) {
        return canCollideCheck && hardness >= 0F;
    }

    public static boolean shouldAttempt(boolean blocking, boolean breakable) {
        return blocking && breakable;
    }

    public static boolean confirmedBlockChange(
            int targetX,
            int targetY,
            int targetZ,
            int originalId,
            int originalData,
            int observedX,
            int observedY,
            int observedZ,
            int currentId,
            int currentData) {
        return targetX == observedX
                && targetY == observedY
                && targetZ == observedZ
                && (originalId != currentId || originalData != currentData);
    }
}
