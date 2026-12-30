package me.hufman.androidautoidrive.lab

/**
 * Suppresses high-frequency vehicle CDS callbacks in the remoting journal so RHMI browse/setData
 * lines stay visible without a separate verbosity flag.
 */
object LabRemotingCdsFilter {
    private val suppressedProperties = setOf(
        "navigation.GPSPosition",
        "navigation.GPSExtendedInfo",
        "navigation.currentPositionDetailedInfo",
        "navigation.guidanceStatus",
        "vehicle.time",
        "engine.temperature",
        "driving.averageSpeed",
        "driving.odometer",
        "driving.averageConsumption",
        "driving.parkingBrake",
        "driving.gear",
        "driving.drivingStyle",
        "sensors.fuel",
        "sensors.battery",
        "sensors.seatOccupiedPassenger",
        "controls.windowPassengerRear",
        "controls.windowDriverRear",
        "controls.windowPassengerFront",
        "controls.windowDriverFront",
        "engine.info",
    )

    fun shouldLogProperty(propertyId: String?): Boolean {
        if (propertyId.isNullOrBlank()) {
            return true
        }
        return propertyId !in suppressedProperties
    }
}