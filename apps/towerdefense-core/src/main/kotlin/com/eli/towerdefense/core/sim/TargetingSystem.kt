package com.eli.towerdefense.core.sim

import com.eli.towerdefense.core.model.TargetPriority
import kotlin.math.hypot

object TargetingSystem {
    fun selectTarget(
        towerX: Float,
        towerY: Float,
        range: Float,
        priority: TargetPriority,
        canHitGround: Boolean,
        canHitAir: Boolean,
        revealsStealth: Boolean,
        enemies: List<EnemyEntity>
    ): EnemyEntity? {
        var best: EnemyEntity? = null
        var bestScore = Float.NEGATIVE_INFINITY

        for (enemy in enemies) {
            if (enemy.isDead || enemy.reachedEnd) continue
            if (enemy.def.isAir && !canHitAir) continue
            if (!enemy.def.isAir && !canHitGround) continue
            if (!enemy.isCurrentlyVisibleTo(revealsStealth)) continue

            val dx = enemy.x - towerX
            val dy = enemy.y - towerY
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist > range + enemy.def.radius * 0.4f) continue

            val score = when (priority) {
                TargetPriority.FIRST -> enemy.pathProgress
                TargetPriority.LAST -> -enemy.pathProgress
                TargetPriority.STRONGEST -> enemy.hp + enemy.shieldHp + if (enemy.def.isBoss) 50_000f else 0f
                TargetPriority.WEAKEST -> -(enemy.hp + enemy.shieldHp)
                TargetPriority.CLOSEST -> -dist
            }
            if (best == null || score > bestScore) {
                best = enemy
                bestScore = score
            }
        }
        return best
    }
}
