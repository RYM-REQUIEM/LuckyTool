package com.luckyzyx.luckytool.utils

import com.topjohnwu.superuser.Shell
import kotlin.math.abs

/**
 * Root-backed charging power limiter for OnePlus/Oplus `oplus_chg_v2` devices.
 *
 * Uses `/proc/oplus-votable/<NODE>/{force_val,force_active}` (since `.../vote` is gated by
 * `OPLUS_CHG[DEBUG_AUTH]` on ColorOS 17 / OnePlus 13R) while strictly emulating kernel
 * `type=Min` semantics in userspace:
 * - Never activates `DEBUG_FORCE_CLIENT` unless `targetMa < min(active non-forced voters)`.
 * - Never overrides `<= 0` mA disable votes or thermal throttling voters.
 * - Auto-releases all forced votables whenever battery temperature reaches >= 43.0°C.
 */
object ChargingPowerUtils {

    private const val TAG = "ChargingPowerUtils"
    const val MIN_WATTS = 1
    /** Sanity ceiling only; UI slider upper bound auto-detects from device_power (e.g. 80 W on 13R). */
    const val MAX_WATTS = 240
    const val DEFAULT_WATTS = 80

    /** Release forced limits at or above 43.0°C; allow re-engaging below 40.5°C. */
    const val THERMAL_RELEASE_DECI_C = 430
    const val THERMAL_RESUME_DECI_C = 405

    private const val VOTABLE_ROOT = "/proc/oplus-votable"
    private const val OPLUS_COMMON = "/sys/class/oplus_chg/common"
    private const val OPLUS_BATTERY = "/sys/class/oplus_chg/battery"
    private const val PSY_USB = "/sys/class/power_supply/usb"
    private const val PSY_BATTERY = "/sys/class/power_supply/battery"
    private const val PLC_PROTOCOL = "/proc/charger/plc/current_protocol"

    val CONTROLLED_VOTABLES = listOf(
        "WIRED_ICL",
        "WIRED_FCC",
        "VOOC_CURR",
        "PPS_CURR",
        "UFCS_CURR",
    )

    private val VOTER_LINE_RE = Regex("""^(\S+):\s+(\S+):\s+en=([01])\s+v=(-?\d+)""")
    private val EFFECTIVE_LINE_RE = Regex("""^(\S+):\s+effective=(\S+)\s+type=\S+\s+v=(-?\d+)""")
    private val BRACKET_TOKEN_RE = Regex("""\[([^\]]+)]""")

    data class VotableSnapshot(
        val name: String,
        val forceActive: Boolean = false,
        val forceVal: Int = 0,
        val effectiveVoter: String = "",
        val effectiveVal: Int = 0,
        val stockMinVoter: String = "",
        val stockMinVal: Int? = null,
    )

    data class ChargingTelemetry(
        val supported: Boolean = false,
        val devicePowerMw: Int = 80_000,
        val adapterPowerMw: Int = 0,
        val cpaPowerMw: Int = 0,
        val vbusMv: Int = 0,
        val ibusMa: Int = 0,
        val vbatMv: Int = 0,
        val ibatMa: Int = 0,
        val battTempDeciC: Int = 0,
        val capacity: Int = 0,
        val online: Boolean = false,
        val status: String = "",
        val usbType: String = "",
        val plcProtocol: String = "",
        val voocCharging: Boolean = false,
        val ppsCharging: Boolean = false,
        val votables: Map<String, VotableSnapshot> = emptyMap(),
    ) {
        val devicePowerW: Int get() = (devicePowerMw / 1000).coerceIn(MIN_WATTS, MAX_WATTS)
        val adapterPowerW: Double get() = adapterPowerMw / 1000.0
        val usbPowerW: Double get() = (vbusMv.toDouble() * abs(ibusMa).toDouble()) / 1_000_000.0
        val battPowerW: Double get() = (vbatMv.toDouble() * ibatMa.toDouble()) / 1_000_000.0
        val battTempC: Double get() = battTempDeciC / 10.0
        val isThermalRelease: Boolean get() = battTempDeciC >= THERMAL_RELEASE_DECI_C
        val anyForceActive: Boolean get() = votables.values.any { it.forceActive }

        val activeProtocolLabel: String
            get() {
                if (!online) return "Offline"
                if (voocCharging || plcProtocol.contains("vooc", ignoreCase = true)) {
                    return if (devicePowerMw >= 65_000) "SuperVOOC" else "VOOC"
                }
                if (ppsCharging || plcProtocol.contains("pps", ignoreCase = true) ||
                    usbType.equals("PD_PPS", ignoreCase = true)
                ) return "PD PPS"
                if (plcProtocol.contains("ufcs", ignoreCase = true)) return "UFCS"
                if (usbType.isNotBlank()) return usbType
                if (plcProtocol.isNotBlank()) return plcProtocol
                return "Wired"
            }

        /** Human-readable effective winner summary for the primary wired input rail. */
        val primaryLimiterLabel: String
            get() {
                val node = when {
                    voocCharging || plcProtocol.contains("vooc", ignoreCase = true) -> votables["VOOC_CURR"]
                    ppsCharging || plcProtocol.contains("pps", ignoreCase = true) -> votables["PPS_CURR"]
                    plcProtocol.contains("ufcs", ignoreCase = true) -> votables["UFCS_CURR"]
                    else -> votables["WIRED_ICL"]
                } ?: votables["WIRED_ICL"] ?: return "—"
                return "${node.name}: ${node.effectiveVal} mA (${node.effectiveVoter})"
            }
    }

    data class ApplyResult(
        val success: Boolean,
        val releasedForThermal: Boolean = false,
        val appliedTargets: Map<String, Int> = emptyMap(),
        val telemetry: ChargingTelemetry = ChargingTelemetry(),
    )

    private fun readCommands(): Array<String> = buildList {
        add("if [ -e $VOTABLE_ROOT/WIRED_ICL/force_active ] && [ -e $VOTABLE_ROOT/WIRED_ICL/force_val ]; then echo SUP=1; else echo SUP=0; fi")
        add("echo DEV_PWR=\$(cat $OPLUS_COMMON/device_power 2>/dev/null)")
        add("echo ADP_PWR=\$(cat $OPLUS_COMMON/adapter_power 2>/dev/null)")
        add("echo CPA_PWR=\$(cat $OPLUS_COMMON/cpa_power 2>/dev/null)")
        add("echo VBUS=\$(cat $PSY_USB/voltage_now 2>/dev/null)")
        add("echo IBUS=\$(cat $PSY_USB/current_now 2>/dev/null)")
        add("echo ONLINE=\$(cat $PSY_USB/online 2>/dev/null)")
        add("echo USB_TYPE=\$(cat $PSY_USB/usb_type 2>/dev/null)")
        add("echo VBAT=\$(cat $PSY_BATTERY/voltage_now 2>/dev/null)")
        add("echo IBAT=\$(cat $PSY_BATTERY/current_now 2>/dev/null)")
        add("echo TEMP=\$(cat $PSY_BATTERY/temp 2>/dev/null)")
        add("echo CAP=\$(cat $PSY_BATTERY/capacity 2>/dev/null)")
        add("echo STATUS=\$(cat $PSY_BATTERY/status 2>/dev/null)")
        add("echo PLC=\$(cat $PLC_PROTOCOL 2>/dev/null)")
        add("echo VOOC_ING=\$(cat $OPLUS_BATTERY/voocchg_ing 2>/dev/null)")
        add("echo PPS_ING=\$(cat $OPLUS_BATTERY/ppschg_ing 2>/dev/null)")
        for (node in CONTROLLED_VOTABLES) {
            val dir = "$VOTABLE_ROOT/$node"
            add("if [ -d $dir ]; then echo FA:$node:\$(cat $dir/force_active 2>/dev/null); echo FV:$node:\$(cat $dir/force_val 2>/dev/null); sed \"s/^/ST:$node:/\" $dir/status 2>/dev/null; fi")
        }
    }.toTypedArray()

    /** Reads current hardware charging telemetry and all 5 controlled votable states in one root call. */
    fun readTelemetry(): ChargingTelemetry = try {
        val result = Shell.cmd(*readCommands()).exec()
        val parsed = parseTelemetry(result.out)
        if (!parsed.supported) {
            LogUtils.w(
                TAG,
                "readTelemetry",
                "unsupported: isSuccess=${result.isSuccess} code=${result.code} out=${result.out.size} err=${result.err.take(3)}",
                true,
            )
        }
        parsed
    } catch (t: Throwable) {
        LogUtils.e(TAG, "readTelemetry", "$t", true)
        ChargingTelemetry(supported = false)
    }

    private fun parseTelemetry(lines: List<String>): ChargingTelemetry {
        var supported = false
        var devicePowerMw = 80_000
        var adapterPowerMw = 0
        var cpaPowerMw = 0
        var vbusMv = 0
        var ibusMa = 0
        var vbatMv = 0
        var ibatMa = 0
        var battTempDeciC = 0
        var capacity = 0
        var online = false
        var status = ""
        var usbType = ""
        var plcProtocol = ""
        var voocCharging = false
        var ppsCharging = false

        val forceActives = HashMap<String, Boolean>()
        val forceVals = HashMap<String, Int>()
        val effectiveVoters = HashMap<String, String>()
        val effectiveVals = HashMap<String, Int>()
        val stockMinVals = HashMap<String, Int>()
        val stockMinVoters = HashMap<String, String>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("SUP=") -> supported = line.substringAfter('=') == "1"
                line.startsWith("DEV_PWR=") -> devicePowerMw = line.substringAfter('=').toIntOrNull() ?: 80_000
                line.startsWith("ADP_PWR=") -> adapterPowerMw = line.substringAfter('=').toIntOrNull() ?: 0
                line.startsWith("CPA_PWR=") -> cpaPowerMw = line.substringAfter('=').toIntOrNull() ?: 0
                line.startsWith("VBUS=") -> {
                    val v = line.substringAfter('=').toIntOrNull() ?: 0
                    vbusMv = if (abs(v) > 50_000) v / 1000 else v
                }
                line.startsWith("IBUS=") -> {
                    val i = line.substringAfter('=').toIntOrNull() ?: 0
                    ibusMa = if (abs(i) > 50_000) i / 1000 else i
                }
                line.startsWith("VBAT=") -> {
                    val v = line.substringAfter('=').toIntOrNull() ?: 0
                    vbatMv = if (abs(v) > 50_000) v / 1000 else v
                }
                line.startsWith("IBAT=") -> {
                    val i = line.substringAfter('=').toIntOrNull() ?: 0
                    // oplus_chg_v2 exposes battery/current_now directly in mA; guard against µA kernels
                    ibatMa = if (abs(i) > 50_000) i / 1000 else i
                }
                line.startsWith("TEMP=") -> battTempDeciC = line.substringAfter('=').toIntOrNull() ?: 0
                line.startsWith("CAP=") -> capacity = line.substringAfter('=').toIntOrNull() ?: 0
                line.startsWith("ONLINE=") -> online = line.substringAfter('=') == "1"
                line.startsWith("STATUS=") -> status = line.substringAfter('=').trim()
                line.startsWith("USB_TYPE=") -> {
                    val rawType = line.substringAfter('=')
                    usbType = BRACKET_TOKEN_RE.find(rawType)?.groupValues?.get(1)?.trim() ?: rawType.trim()
                }
                line.startsWith("PLC=") -> {
                    val rawPlc = line.substringAfter('=')
                    plcProtocol = BRACKET_TOKEN_RE.find(rawPlc)?.groupValues?.get(1)?.trim() ?: rawPlc.trim()
                }
                line.startsWith("VOOC_ING=") -> voocCharging = line.substringAfter('=') == "1"
                line.startsWith("PPS_ING=") -> ppsCharging = line.substringAfter('=') == "1"
                line.startsWith("FA:") -> {
                    val parts = line.split(':', limit = 3)
                    if (parts.size == 3) forceActives[parts[1]] = parts[2].trim() == "1"
                }
                line.startsWith("FV:") -> {
                    val parts = line.split(':', limit = 3)
                    if (parts.size == 3) forceVals[parts[1]] = parts[2].trim().toIntOrNull() ?: 0
                }
                line.startsWith("ST:") -> {
                    val parts = line.split(':', limit = 3)
                    if (parts.size < 3) continue
                    val node = parts[1]
                    val body = parts[2].trim()
                    val effMatch = EFFECTIVE_LINE_RE.find(body)
                    if (effMatch != null) {
                        effectiveVoters[node] = effMatch.groupValues[2]
                        effectiveVals[node] = effMatch.groupValues[3].toIntOrNull() ?: 0
                        continue
                    }
                    val voterMatch = VOTER_LINE_RE.find(body)
                    if (voterMatch != null) {
                        val voter = voterMatch.groupValues[2]
                        val enabled = voterMatch.groupValues[3] == "1"
                        val value = voterMatch.groupValues[4].toIntOrNull() ?: continue
                        if (enabled && voter != "DEBUG_FORCE_CLIENT") {
                            val prev = stockMinVals[node]
                            if (prev == null || value < prev) {
                                stockMinVals[node] = value
                                stockMinVoters[node] = voter
                            }
                        }
                    }
                }
            }
        }

        val votables = LinkedHashMap<String, VotableSnapshot>()
        for (node in CONTROLLED_VOTABLES) {
            if (node in forceActives || node in effectiveVals || node in stockMinVals) {
                votables[node] = VotableSnapshot(
                    name = node,
                    forceActive = forceActives[node] == true,
                    forceVal = forceVals[node] ?: 0,
                    effectiveVoter = effectiveVoters[node] ?: "",
                    effectiveVal = effectiveVals[node] ?: 0,
                    stockMinVoter = stockMinVoters[node] ?: "",
                    stockMinVal = stockMinVals[node],
                )
            }
        }

        return ChargingTelemetry(
            supported = supported,
            devicePowerMw = devicePowerMw,
            adapterPowerMw = adapterPowerMw,
            cpaPowerMw = cpaPowerMw,
            vbusMv = vbusMv,
            ibusMa = ibusMa,
            vbatMv = vbatMv,
            ibatMa = ibatMa,
            battTempDeciC = battTempDeciC,
            capacity = capacity,
            online = online,
            status = status,
            usbType = usbType,
            plcProtocol = plcProtocol,
            voocCharging = voocCharging,
            ppsCharging = ppsCharging,
            votables = votables,
        )
    }

    /**
     * Computes target current (mA) per votable node for [watts] using live bus/battery voltages
     * when applicable, and nominal protocol voltages otherwise.
     */
    fun computeTargetsMa(watts: Int, t: ChargingTelemetry): Map<String, Int> {
        // P(W) = V(mV) * I(mA) / 1_000_000  =>  I(mA) = P(W) * 1_000_000 / V(mV)
        val targetMicroW = watts.coerceIn(MIN_WATTS, MAX_WATTS).toLong() * 1_000_000L
        val liveVbus = t.vbusMv.takeIf { it in 4000..22000 }
        val liveVbat = (t.vbatMv.takeIf { it in 3000..4650 } ?: 4000).toLong()

        val isVooc = t.voocCharging || t.plcProtocol.contains("vooc", ignoreCase = true)
        val isPps = t.ppsCharging || t.plcProtocol.contains("pps", ignoreCase = true) ||
            t.usbType.equals("PD_PPS", ignoreCase = true)
        val isUfcs = t.plcProtocol.contains("ufcs", ignoreCase = true)

        val buckVbus = (liveVbus ?: 5000).toLong()
        val voocVbus = (if (isVooc && liveVbus != null && liveVbus >= 7000) liveVbus else 10_500).toLong()
        val ppsVbus = (if (isPps && liveVbus != null && liveVbus >= 7000) liveVbus else 11_000).toLong()
        val ufcsVbus = (if (isUfcs && liveVbus != null && liveVbus >= 7000) liveVbus else 11_000).toLong()

        return mapOf(
            "WIRED_ICL" to (targetMicroW / buckVbus).toInt().coerceIn(100, 15_000),
            "WIRED_FCC" to (targetMicroW / liveVbat).toInt().coerceIn(100, 20_000),
            "VOOC_CURR" to (targetMicroW / voocVbus).toInt().coerceIn(250, 15_000),
            "PPS_CURR" to (targetMicroW / ppsVbus).toInt().coerceIn(250, 15_000),
            "UFCS_CURR" to (targetMicroW / ufcsVbus).toInt().coerceIn(250, 15_000),
        )
    }

    /**
     * Applies [watts] cap safely across supported votables.
     *
     * If battery temperature exceeds [THERMAL_RELEASE_DECI_C] (or hysteresis isn't cleared yet
     * while [currentlyThermalReleased] is true), releases all forced votables so stock thermal
     * control keeps full priority.
     */
    fun applyLimit(
        watts: Int,
        currentlyThermalReleased: Boolean = false,
    ): ApplyResult {
        val before = readTelemetry()
        if (!before.supported) return ApplyResult(success = false, telemetry = before)

        val shouldReleaseThermal = before.battTempDeciC >= THERMAL_RELEASE_DECI_C ||
            (currentlyThermalReleased && before.battTempDeciC > THERMAL_RESUME_DECI_C)
        if (shouldReleaseThermal) {
            clearLimit()
            return ApplyResult(
                success = true,
                releasedForThermal = true,
                telemetry = readTelemetry(),
            )
        }

        val clampedWatts = watts.coerceIn(MIN_WATTS, MAX_WATTS)
        val targets = computeTargetsMa(clampedWatts, before)
        val applied = LinkedHashMap<String, Int>()
        val cmds = ArrayList<String>()

        for (node in CONTROLLED_VOTABLES) {
            val snap = before.votables[node] ?: continue
            val targetMa = targets[node] ?: continue
            val stockMin = snap.stockMinVal
            val dir = "$VOTABLE_ROOT/$node"
            // Never override a <=0 disable vote or raise a limit above active thermal/spec voters.
            if (stockMin != null && stockMin > 0 && targetMa < stockMin) {
                cmds.add("echo $targetMa > $dir/force_val")
                cmds.add("echo 1 > $dir/force_active")
                applied[node] = targetMa
            } else {
                cmds.add("echo 0 > $dir/force_active")
                cmds.add("echo 0 > $dir/force_val")
            }
        }

        return try {
            val ok = if (cmds.isNotEmpty()) {
                val res = Shell.cmd(*cmds.toTypedArray()).exec()
                if (!res.isSuccess) {
                    LogUtils.w(TAG, "applyLimit", "code=${res.code} err=${res.err.take(3)}", true)
                }
                res.isSuccess
            } else true
            val after = readTelemetry()
            ApplyResult(
                success = ok,
                releasedForThermal = false,
                appliedTargets = applied,
                telemetry = after,
            )
        } catch (t: Throwable) {
            LogUtils.e(TAG, "applyLimit", "$t", true)
            ApplyResult(success = false, telemetry = before)
        }
    }

    /** Clears all forced charging current limits and restores stock kernel voter control. */
    fun clearLimit(): Boolean {
        val cmds = CONTROLLED_VOTABLES.map { node ->
            val dir = "$VOTABLE_ROOT/$node"
            "if [ -e $dir/force_val ]; then echo 0 > $dir/force_active; echo 0 > $dir/force_val; fi"
        }
        return try {
            val res = Shell.cmd(*cmds.toTypedArray()).exec()
            if (!res.isSuccess) {
                LogUtils.w(TAG, "clearLimit", "code=${res.code} err=${res.err.take(3)}", true)
            }
            res.isSuccess
        } catch (t: Throwable) {
            LogUtils.e(TAG, "clearLimit", "$t", true)
            false
        }
    }
}
