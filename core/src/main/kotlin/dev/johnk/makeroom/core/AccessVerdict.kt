package dev.johnk.makeroom.core

/**
 * The three verdicts shown on the model panel, kept apart so a clear travel path
 * is never read as a clear door turn.
 *
 * The door turn is reported on its own. It does not block the route, so it is
 * named as advisory, and the overall line still says when the door turn is short.
 */
data class AccessVerdict(
    val overall: String,
    val route: String,
    val turning: String,
    val moves: String?,
    val turningShort: Boolean,
    val routeClear: Boolean,
)

private fun cmText(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
}

fun accessVerdict(
    routeOpenMoments: Int,
    momentCount: Int,
    currentRouteOpen: Boolean,
    doorFreeCm: Double,
    turnNeedCm: Double,
    movesApplied: Int,
    movesTotal: Int,
    routeShortCm: Double? = null,
    blockedByTurn: Boolean = false,
): AccessVerdict {
    val allOpen = momentCount > 0 && routeOpenMoments == momentCount
    val turningKnown = doorFreeCm > 1.0
    val shortTurn = if (turningKnown) turnNeedCm - doorFreeCm else 0.0
    val turningShort = turningKnown && shortTurn > 0.05

    val route = when {
        allOpen -> "Route · open · " + routeOpenMoments + "/" + momentCount + " moments"
        currentRouteOpen -> "Route · open · " + routeOpenMoments + "/" + momentCount + " moments"
        blockedByTurn -> "Route · blocked · turn too tight"
        routeShortCm != null && routeShortCm > 0.05 -> "Route · blocked · " + cmText(routeShortCm) + " cm short"
        else -> "Route · blocked"
    }

    val turning = when {
        !turningKnown -> "Turning clearance · advisory · measured with the route"
        turningShort -> "Turning clearance · advisory · " + cmText(doorFreeCm) + " of " + cmText(turnNeedCm) +
            " cm · " + cmText(shortTurn) + " cm short"
        else -> "Turning clearance · advisory · " + cmText(doorFreeCm) + " of " + cmText(turnNeedCm) + " cm · fits"
    }

    val overall = when {
        !allOpen && !currentRouteOpen -> "Overall · route blocked"
        !allOpen -> "Overall · route open in " + routeOpenMoments + " of " + momentCount + " moments"
        turningShort -> "Overall · path open · door turn still " + cmText(shortTurn) + " cm short"
        else -> "Overall · path open · door turn fits"
    }

    val moves = when {
        movesTotal <= 0 -> null
        movesApplied >= movesTotal -> movesTotal.toString() + " of " + movesTotal + " moves applied"
        movesApplied > 0 -> null
        else -> null
    }

    return AccessVerdict(overall, route, turning, moves, turningShort, allOpen)
}
