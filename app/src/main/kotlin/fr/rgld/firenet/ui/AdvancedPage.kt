package fr.rgld.firenet.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fr.rgld.firenet.R
import fr.rgld.firenet.core.model.StoveControls
import fr.rgld.firenet.core.model.wholeNumber
import fr.rgld.firenet.core.model.StoveData

@Composable
fun AdvancedPage(
    data: StoveData,
    controls: StoveControls,
    enabled: Boolean,
    change: ((StoveControls) -> StoveControls) -> Unit,
) {
    val degrees = { value: Int -> "$value °C" }
    val signed = { value: Int -> if (value > 0) "+$value" else "$value" }

    Section {
        SwitchRow(stringResource(R.string.eco_mode), controls.ecoMode, enabled) { on -> change { it.copy(ecoMode = on) } }
    }
    Section {
        SliderRow(stringResource(R.string.room_power_request), controls.roomPowerRequest, 1..4, enabled) { value ->
            change { it.copy(roomPowerRequest = value) }
        }
    }
    Section {
        SwitchRow(stringResource(R.string.frost_protection), controls.frostProtectionActive, enabled) { on ->
            change { it.copy(frostProtectionActive = on) }
        }
        if (controls.frostProtectionActive) {
            SliderRow(
                stringResource(R.string.trigger_temperature), controls.frostProtectionTemperature.wholeNumber() ?: 4,
                4..10, enabled, format = degrees,
            ) { value -> change { it.copy(frostProtectionTemperature = value.toString()) } }
        }
    }
    Section {
        SliderRow(
            stringResource(R.string.temperature_calibration), controls.temperatureOffset.wholeNumber() ?: 0,
            -3..3, enabled, format = { "${signed(it)} °C" },
        ) { value -> change { it.copy(temperatureOffset = value.toString()) } }
    }
    val features = data.stoveFeatures
    if (features.multiAir1 || features.multiAir2) Section(stringResource(R.string.convection_fans)) {
        if (features.multiAir1) FanRows(
            1, controls.convectionFan1Active, controls.convectionFan1Level, controls.convectionFan1Area, enabled, signed,
            onActive = { on -> change { it.copy(convectionFan1Active = on) } },
            onLevel = { value -> change { it.copy(convectionFan1Level = value) } },
            onArea = { value -> change { it.copy(convectionFan1Area = value) } },
        )
        if (features.multiAir2) FanRows(
            2, controls.convectionFan2Active, controls.convectionFan2Level, controls.convectionFan2Area, enabled, signed,
            onActive = { on -> change { it.copy(convectionFan2Active = on) } },
            onLevel = { value -> change { it.copy(convectionFan2Level = value) } },
            onArea = { value -> change { it.copy(convectionFan2Area = value) } },
        )
    }
    if (data.sensors.hasOven) {
        Section {
            SliderRow(
                stringResource(R.string.bake_temperature), controls.bakeTemperature.wholeNumber() ?: 180,
                100..250, enabled, step = 5, format = degrees,
            ) { value -> change { it.copy(bakeTemperature = value.toString()) } }
        }
    }
}

@Composable
private fun FanRows(
    number: Int,
    active: Boolean,
    level: Int,
    area: Int,
    enabled: Boolean,
    signed: (Int) -> String,
    onActive: (Boolean) -> Unit,
    onLevel: (Int) -> Unit,
    onArea: (Int) -> Unit,
) {
    SwitchRow(stringResource(R.string.fan_number, number), active, enabled, onChange = onActive)
    if (active) {
        SliderRow(stringResource(R.string.speed_level), level, 0..5, enabled, onChange = onLevel)
        SliderRow(stringResource(R.string.heating_area), area, -30..30, enabled, format = signed, onChange = onArea)
    }
}
