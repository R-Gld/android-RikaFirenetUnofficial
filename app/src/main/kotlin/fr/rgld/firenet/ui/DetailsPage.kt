package fr.rgld.firenet.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import fr.rgld.firenet.R
import fr.rgld.firenet.core.model.StoveData
import fr.rgld.firenet.core.model.StoveFault

@Composable
fun DetailsPage(data: StoveData) {
    val sensors = data.sensors
    val locale = LocalConfiguration.current.locales[0]
    fun decimal(value: Double) = String.format(locale, "%.1f", value)
    fun percent(permille: Int) = "${decimal(permille / 10.0)} %"

    Section(stringResource(R.string.safety_and_diagnostics)) {
        val faults = StoveFault.of(sensors.statusError) + StoveFault.of(sensors.statusWarning)
        val doorOpen = StoveFault.DOOR_OPEN in faults
        val lidOpen = StoveFault.PELLET_LID_OPEN in faults
        ValueRow(stringResource(R.string.door), stringResource(if (doorOpen) R.string.open else R.string.closed), doorOpen)
        ValueRow(stringResource(R.string.cover), stringResource(if (lidOpen) R.string.open else R.string.closed), lidOpen)
        val safe = sensors.inputUpperTemperatureLimiter
        ValueRow(
            stringResource(R.string.temperature_limiter),
            stringResource(if (safe) R.string.internal_temperature_ok else R.string.overheating), !safe,
        )
        ValueRow(stringResource(R.string.wifi_signal), "${sensors.statusWifiStrength} dBm", sensors.statusWifiStrength < -80)
    }
    Section(stringResource(R.string.sensor_information)) {
        ValueRow(stringResource(R.string.ambient_temperature), "${sensors.inputRoomTemperature} °C")
        ValueRow(stringResource(R.string.flame_temperature), "${sensors.inputFlameTemperature} °C")
        ValueRow(stringResource(R.string.board_temperature), "${sensors.inputBoardTemperature} °C")
        if (sensors.hasOven) ValueRow(stringResource(R.string.oven_temperature), "${sensors.inputBakeTemperature} °C")
        ValueRow(
            stringResource(R.string.external_request),
            stringResource(if (sensors.inputExternalRequest) R.string.yes else R.string.no),
        )
    }
    Section(stringResource(R.string.outputs)) {
        ValueRow(
            stringResource(R.string.diagonal_motor),
            "${percent(sensors.outputDischargeMotor)} · ${sensors.outputDischargeCurrent} mA",
        )
        ValueRow(
            stringResource(R.string.horizontal_motor),
            "${percent(sensors.outputInsertionMotor)} · ${sensors.outputInsertionCurrent} mA",
        )
        ValueRow(stringResource(R.string.combustion_gas_fan), "${sensors.outputIDFan} / ${sensors.outputIDFanTarget} rpm")
        ValueRow(
            stringResource(R.string.air_dampers),
            "${percent(sensors.outputAirFlaps)} / ${percent(sensors.outputAirFlapsTargetPosition)}",
        )
        ValueRow(stringResource(R.string.ignition), stringResource(if (sensors.outputIgnition) R.string.on else R.string.off))
    }
    Section(stringResource(R.string.usage)) {
        ValueRow(stringResource(R.string.pellet_hours), "${sensors.parameterRuntimePellets} h")
        ValueRow(stringResource(R.string.wood_hours), "${decimal(sensors.parameterRuntimeLogs / 60.0)} h")
        ValueRow(stringResource(R.string.on_off_cycles), "${sensors.parameterOnOffCycleCount}")
        ValueRow(stringResource(R.string.ignition_count), "${sensors.parameterIgnitionCount}")
        ValueRow(stringResource(R.string.total_consumption), "${sensors.parameterFeedRateTotal} kg")
        ValueRow(
            stringResource(R.string.before_maintenance),
            "${sensors.parameterServiceCountdownKg} kg · ${sensors.parameterServiceCountdownTime} h",
            sensors.parameterServiceCountdownKg < 50,
        )
    }
    Section(stringResource(R.string.system_information)) {
        data.stoveType?.let { ValueRow(stringResource(R.string.model), it) }
        data.oem?.let { ValueRow(stringResource(R.string.manufacturer), it) }
        ValueRow(stringResource(R.string.serial_number), "${sensors.parameterFabricationNumber}")
        ValueRow(
            stringResource(R.string.firmware_version),
            "MB ${sensors.parameterVersionMainBoard} · TFT ${sensors.parameterVersionTFT} · WiFi ${sensors.parameterVersionWiFi}",
        )
    }
}
