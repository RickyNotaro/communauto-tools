package com.communauto.tools.data.model

/** The car currently reserved. Only [carId] is guaranteed. */
data class Booking(
    val carId: Int,
    val vehicle: Vehicle?,
    /** When this app made the booking; null if it was made elsewhere. */
    val bookedAt: Long? = null,
)

sealed interface BookingResult {
    data class Booked(val booking: Booking) : BookingResult
    data class Refused(val reason: Refusal, val message: String) : BookingResult
}

/** What a refusal says about trying again. */
enum class Refusal {
    /** Only this car is affected: another one may work. */
    THIS_VEHICLE,

    /** A glitch on their side: the same request may work later. */
    TEMPORARY,

    /** The account cannot book anything until the user acts. */
    ACCOUNT,
}

/** Explains a `CreateBookingError` code, as named by the service itself. */
fun bookingRefusal(errorType: Int?, serverMessage: String?): BookingResult.Refused {
    val (reason, message) = when (errorType) {
        2 -> Refusal.TEMPORARY to "Communauto n'arrive pas à joindre le véhicule"
        3 -> Refusal.THIS_VEHICLE to "Vous avez réservé ce véhicule trop de fois de suite"
        4 -> Refusal.ACCOUNT to "Aucune carte de crédit au dossier"
        5 -> Refusal.ACCOUNT to "Compte inactif"
        7 -> Refusal.THIS_VEHICLE to "Ce véhicule n'est plus disponible"
        8, 10 -> Refusal.THIS_VEHICLE to "Ce véhicule ne peut pas être réservé"
        9, 11 -> Refusal.ACCOUNT to "Compte non autorisé à réserver"
        12, 19 -> Refusal.ACCOUNT to "Solde en souffrance"
        13, 20 -> Refusal.ACCOUNT to "Solde impayé"
        14 -> Refusal.ACCOUNT to "Carte de crédit expirée"
        15, 18 -> Refusal.ACCOUNT to "Prélèvement automatique refusé"
        16 -> Refusal.THIS_VEHICLE to "Ce véhicule est hors de votre ville"
        17 -> Refusal.ACCOUNT to "Vous avez déjà une réservation en cours"
        21 -> Refusal.ACCOUNT to "Limite de crédit dépassée"
        else -> Refusal.TEMPORARY to "Réservation refusée par Communauto"
    }
    return BookingResult.Refused(reason, serverMessage?.takeIf { it.isNotBlank() } ?: message)
}

/** Explains a `CancelBookingError` code. */
fun cancelRefusal(errorType: Int?, serverMessage: String?): String =
    serverMessage?.takeIf { it.isNotBlank() } ?: when (errorType) {
        3 -> "Aucune réservation à annuler"
        4 -> "Le véhicule est déjà en cours d'utilisation"
        else -> "Annulation refusée par Communauto"
    }
