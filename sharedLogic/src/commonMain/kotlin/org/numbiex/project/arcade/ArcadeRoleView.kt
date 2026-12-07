package org.numbiex.project.arcade

data class ArcadeRoleView(
    val role: ArcadeRole,
    val tick: Int,
    val phase: ArcadePhase,
    val fanOn: Boolean? = null,
    val mistOn: Boolean? = null,
    val primaryTemperature: Double? = null,
    val backupTemperature: Double? = null,
    val primaryFresh: Boolean? = null,
    val probeChecked: Boolean? = null,
    val greenhouseTemperature: Double? = null,
    val lastReceivedTemperature: Double? = null,
    val readingAgeTicks: Int? = null,
    val stale: Boolean? = null,
    val transmitEveryTicks: Int? = null,
    val freshnessLimitTicks: Int? = null,
    val timeline: List<ArcadeTimelineEvent>,
)

internal fun ArcadeSnapshot.viewFor(role: ArcadeRole): ArcadeRoleView =
    when (game) {
        ArcadeGame.GREENHOUSE_SHIFT -> {
            if (role == ArcadeRole.OPERATOR) {
                ArcadeRoleView(
                    role = role,
                    tick = tick,
                    phase = phase,
                    fanOn = fanOn,
                    mistOn = mistOn,
                    greenhouseTemperature = greenhouseTemperature,
                    timeline = visibleTimeline(role),
                )
            } else {
                ArcadeRoleView(
                    role = role,
                    tick = tick,
                    phase = phase,
                    primaryTemperature = primaryTemperature,
                    backupTemperature = backupTemperature,
                    primaryFresh = !primaryFrozen,
                    probeChecked = probeChecked,
                    timeline = visibleTimeline(role),
                )
            }
        }

        ArcadeGame.PACKET_POST -> {
            if (role == ArcadeRole.SENDER) {
                ArcadeRoleView(
                    role = role,
                    tick = tick,
                    phase = phase,
                    transmitEveryTicks = transmitEveryTicks,
                    timeline = visibleTimeline(role),
                )
            } else {
                val age = lastReceivedTick?.let { tick - it }
                ArcadeRoleView(
                    role = role,
                    tick = tick,
                    phase = phase,
                    lastReceivedTemperature = lastReceivedTemperature,
                    readingAgeTicks = age,
                    stale = age?.let { it > freshnessLimitTicks },
                    freshnessLimitTicks = freshnessLimitTicks,
                    timeline = visibleTimeline(role),
                )
            }
        }
    }

private fun ArcadeSnapshot.visibleTimeline(role: ArcadeRole): List<ArcadeTimelineEvent> =
    timeline.filter { phase == ArcadePhase.DEBRIEF || it.audience == null || role in it.audience }
