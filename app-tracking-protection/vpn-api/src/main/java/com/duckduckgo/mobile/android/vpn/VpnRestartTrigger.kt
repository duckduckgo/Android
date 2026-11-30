/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.mobile.android.vpn

/**
 * Why a VPN restart was requested. Reported as the `trigger` field of the VPN restart wide event, so [value] is a
 * stable wire value: don't rename it.
 */
enum class VpnRestartTrigger(val value: String) {
    /** The user changed something that needs the tunnel rebuilt: an exclusion list, a settings toggle, a location. */
    USER_ACTION("user_action"),

    /** A newly installed app has to be routed or excluded. */
    NEW_APP("new_app"),

    /** Remote config or an exception list changed. */
    CONFIG_CHANGE("config_change"),

    /** The user changed the VPN's DNS server. */
    DNS_CHANGE("dns_change"),

    /** The VPN lost connectivity and restarts to recover it. */
    CONNECTIVITY_LOSS("connectivity_loss"),

    /** Recovery from a failed tunnel. */
    FAILURE_RECOVERY("failure_recovery"),

    /** The VPN server asked the client to move to another server. */
    SERVER_MIGRATION("server_migration"),

    /** The tunnel keys were rotated. */
    REKEY("rekey"),

    /** The device timezone changed. */
    TIMEZONE_CHANGE("timezone_change"),

    /** A VPN feature was registered while the VPN was running. */
    FEATURE_REGISTERED("feature_registered"),

    /** A VPN feature was unregistered while another one keeps the VPN running. */
    FEATURE_UNREGISTERED("feature_unregistered"),

    /** Internal builds: debug settings screens and the debug restart broadcast. */
    INTERNAL("internal"),

    /** A caller that did not say why, or a value this build does not recognise. */
    UNKNOWN("unknown"),
    ;

    companion object {
        /** Parses a [value] back into a trigger; unknown or missing values become [UNKNOWN]. */
        fun fromValue(value: String?): VpnRestartTrigger = entries.firstOrNull { it.value == value } ?: UNKNOWN
    }
}
