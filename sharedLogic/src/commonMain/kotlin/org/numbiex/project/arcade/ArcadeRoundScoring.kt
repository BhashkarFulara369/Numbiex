package org.numbiex.project.arcade

data class ArcadeRoundOutcome(
    val score: Int,
    val stars: Int,
    val headline: String,
    val detail: String,
)

object ArcadeRoundScoring {
    fun evaluate(snapshot: ArcadeSnapshot): ArcadeRoundOutcome =
        when (snapshot.game) {
            ArcadeGame.GREENHOUSE_SHIFT -> {
                val score = (snapshot.inRangeTicks * 10 + if (snapshot.probeChecked) 20 else 0).coerceIn(0, 100)
                val headline =
                    when {
                        score >= 90 -> "Greenhouse protected!"
                        score >= 65 -> "A strong recovery"
                        else -> "Try a different plan"
                    }
                ArcadeRoundOutcome(
                    score = score,
                    stars = stars(score),
                    headline = headline,
                    detail =
                        "The air stayed comfortable for ${snapshot.inRangeTicks} of 8 moments. " +
                            if (snapshot.probeChecked) {
                                "Your team also found the stuck thermometer."
                            } else {
                                "The stuck thermometer was not checked."
                            },
                )
            }

            ArcadeGame.PACKET_POST -> {
                val received = snapshot.timeline.count { it.kind == "packet_received" }
                val lost = snapshot.lostPacketTicks.size
                val staleMoments =
                    snapshot.timeline
                        .filter { it.kind == "stale" }
                        .map { it.tick }
                        .distinct()
                        .size
                val transmissions = received + lost
                val requestedFresh =
                    snapshot.acceptedCommands.any { it.action == ArcadeAction.RequestFreshReading } &&
                        snapshot.timeline.any {
                            it.kind == "packet_received" &&
                                it.tick >
                                (
                                    snapshot.acceptedCommands
                                        .lastOrNull { c ->
                                            c.action == ArcadeAction.RequestFreshReading
                                        }?.acceptedAtTick
                                        ?: Int.MAX_VALUE
                                )
                        }
                val score =
                    (
                        70 + received * 6 - lost * 15 - staleMoments * 6 - (transmissions - 4).coerceAtLeast(0) * 3 +
                            if (requestedFresh) 8 else 0
                    ).coerceIn(0, 100)
                ArcadeRoundOutcome(
                    score = score,
                    stars = stars(score),
                    headline = if (score >= 70) "Reliable delivery!" else "The receiver needed fresher data",
                    detail = "$received messages arrived, $lost were lost, and the receiver spotted stale data $staleMoments times.",
                )
            }
        }

    private fun stars(score: Int) =
        when {
            score >= 85 -> 3
            score >= 65 -> 2
            else -> 1
        }
}
