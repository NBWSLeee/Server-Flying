package top.yukinosuki.serverflying;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class NoclipExit {
    private static final int SEARCH_DISTANCE = 8;

    private NoclipExit() {
    }

    static void moveToSafety(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player.isPassenger()) {
            return;
        }
        ServerLevel level = player.level();
        if (level.noBlockCollision(player, player.getBoundingBox())) {
            return;
        }

        Vec3 nearby = findLanding(player, level, player.position());
        if (nearby != null) {
            player.teleport(new TeleportTransition(level, nearby, Vec3.ZERO, player.getYRot(), player.getXRot(),
                    TeleportTransition.DO_NOTHING));
        } else {
            TeleportTransition spawn = TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING)
                    .withRotation(player.getYRot(), player.getXRot());
            Vec3 landing = findLanding(player, spawn.newLevel(), spawn.position());
            player.teleport(landing == null ? spawn : spawn.withPosition(landing));
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.sendSystemMessage(Messages.message("flight.safe_exit"));
    }

    private static Vec3 findLanding(ServerPlayer player, ServerLevel level, Vec3 origin) {
        Vec3 best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (BlockPos candidate : BlockPos.withinManhattan(BlockPos.containing(origin), SEARCH_DISTANCE)) {
            BlockPos floor = candidate.below();
            if (!level.isInWorldBounds(floor) || !level.isLoaded(candidate)) {
                continue;
            }
            Vec3 position = Vec3.atBottomCenterOf(candidate);
            double squaredDistance = position.distanceToSqr(origin);
            if (squaredDistance >= distance) {
                continue;
            }
            AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(position);
            BlockState ground = level.getBlockState(floor);
            if (box.maxY <= level.getMaxY() && level.getWorldBorder().isWithinBounds(box)
                    && chunksLoaded(level, box)
                    && ground.isFaceSturdy(level, floor, Direction.UP) && !dangerous(ground)
                    && level.noBlockCollision(player, box, true)
                    && level.getBlockStatesIfLoaded(box).noneMatch(NoclipExit::dangerous)) {
                best = position;
                distance = squaredDistance;
            }
        }
        return best;
    }

    private static boolean chunksLoaded(ServerLevel level, AABB box) {
        int minChunkX = SectionPos.blockToSectionCoord(box.minX);
        int maxChunkX = SectionPos.blockToSectionCoord(box.maxX);
        int minChunkZ = SectionPos.blockToSectionCoord(box.minZ);
        int maxChunkZ = SectionPos.blockToSectionCoord(box.maxZ);
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!level.getChunkSource().hasChunk(chunkX, chunkZ)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean dangerous(BlockState state) {
        return state.getBlock() == Blocks.MAGMA_BLOCK || state.getBlock() == Blocks.CACTUS
                || state.getBlock() == Blocks.POWDER_SNOW || state.getBlock() == Blocks.SWEET_BERRY_BUSH
                || state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || !state.getFluidState().isEmpty();
    }
}
