/*
 * Copyright © 2016 AT&T and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.common;

import static java.util.Map.entry;

import java.nio.charset.Charset;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.opendaylight.yang.gen.v1.http.org.openroadm.link.rev250530.span.attributes.LinkConcatenation1.FiberType;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.CAPACITYUNIT;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.CAPACITYUNITBPS;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.CAPACITYUNITGBPS;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.CAPACITYUNITKBPS;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.CAPACITYUNITMBPS;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.CAPACITYUNITTBPS;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.Uuid;
import org.opendaylight.yangtools.yang.common.Uint64;

public final class StringConstants {

    public static final String OPENROADM_DEVICE_MODEL_NAME = "org-openroadm-device";

    public static final String OPENCONFIG_XPDR_DEVICE_MODEL = "openconfig-terminal-device";

    public static final String DEFAULT_NETCONF_NODEID = "controller-config";
    public static final String OPENROADM_DEVICE_VERSION_2_2_1 = "(http://org/openroadm/device?revision=2018-10-19)org-openroadm-device";
    public static final String OPENROADM_DEVICE_VERSION_7_1 = "(http://org/openroadm/device?revision=2020-05-29)org-openroadm-device";

    public static final String OPENCONFIG_DEVICE_VERSION_2_0_0 = "(http://openconfig.net/yang/terminal-device?revision=2021-07-29)openconfig-terminal-device";
    public static final String OPENCONFIG_DEVICE_VERSION_5_6_0 = "(http://openconfig.net/yang/terminal-device?revision=2026-01-14)openconfig-terminal-device";

    public static final String T0_TAPI_MULTILAYER = "T0 - Tapi-Multi-layer Abstracted topology";
    public static final String T0_FULL_MULTILAYER = "T0 - Full Multi-layer topology";
    public static final String SBI_TAPI_TOPOLOGY = "SBI - Multi-layer - TAPI topology";
    public static final String ALIEN_XPDR_TAPI_TOPOLOGY = "Alien-Xponders - TAPI topology";
    // T0_MULTILAYER_UUID = "747c670e-7a07-3dab-b379-5b1cd17402a3"
    public static final Uuid T0_MULTILAYER_UUID = new Uuid(UUID.nameUUIDFromBytes(
        StringConstants.T0_TAPI_MULTILAYER.getBytes(Charset.forName("UTF-8"))).toString());
    // T0_TAPI_MULTILAYER_UUID = "a6c5aed1-dc75-333a-b3a3-b6b70534eae8"
    public static final Uuid T0_TAPI_MULTILAYER_UUID = new Uuid(UUID.nameUUIDFromBytes(
        T0_TAPI_MULTILAYER.getBytes(Charset.forName("UTF-8"))).toString());
    // T0_FULL_MULTILAYER_UUID = "393f09a4-0a0b-3d82-a4f6-1fbbc14ca1a7"
    public static final Uuid T0_FULL_MULTILAYER_UUID = new Uuid(UUID.nameUUIDFromBytes(
        T0_FULL_MULTILAYER.getBytes(Charset.forName("UTF-8"))).toString());
    // SBI_TAPI_TOPOLOGY_UUID = "a21e4756-4d70-3d40-95b6-f7f630b4a13b"
    public static final Uuid SBI_TAPI_TOPOLOGY_UUID = new Uuid(UUID.nameUUIDFromBytes(
        SBI_TAPI_TOPOLOGY.getBytes(Charset.forName("UTF-8"))).toString());
    // ALIEN_XPDR_TAPI_TOPOLOGY_UUID = "4aedacb6-f830-3b3d-983a-a2de06bc373b"
    public static final Uuid ALIEN_XPDR_TAPI_TOPOLOGY_UUID = new Uuid(UUID.nameUUIDFromBytes(
        ALIEN_XPDR_TAPI_TOPOLOGY.getBytes(Charset.forName("UTF-8"))).toString());

    public static final String NETWORK_TOKEN = "NETWORK";
    public static final String TTP_TOKEN = "TTP";
    public static final String CLIENT_TOKEN = "CLIENT";
    public static final String PP_TOKEN = "PP";

    public static final String CLLI_NETWORK = "clli-network";
    public static final String OPENROADM_NETWORK = "openroadm-network";
    public static final String OPENROADM_TOPOLOGY = "openroadm-topology";
    public static final String OTN_NETWORK = "otn-topology";

    public static final String SERVICE_TYPE_100GE_T = "100GEt";
    public static final String SERVICE_TYPE_100GE_M = "100GEm";
    public static final String SERVICE_TYPE_100GE_S = "100GEs";

    public static final String SERVICE_TYPE_OTU4 = "OTU4";
    public static final String SERVICE_TYPE_OTUC2 = "OTUC2";
    public static final String SERVICE_TYPE_OTUC3 = "OTUC3";
    public static final String SERVICE_TYPE_OTUC4 = "OTUC4";

    public static final String SERVICE_TYPE_400GE = "400GE";
    public static final String SERVICE_TYPE_800GE = "800GE";

    public static final String SERVICE_TYPE_10GE = "10GE";

    public static final String SERVICE_TYPE_1GE = "1GE";

    public static final String SERVICE_TYPE_ODU4 = "ODU4";
    public static final String SERVICE_TYPE_ODUC2 = "ODUC2";
    public static final String SERVICE_TYPE_ODUC3 = "ODUC3";
    public static final String SERVICE_TYPE_ODUC4 = "ODUC4";
    public static final String SERVICE_TYPE_OTHER = "other";
    public static final String SERVICE_DIRECTION_AZ = "aToz";
    public static final String SERVICE_DIRECTION_ZA = "zToa";
    public static final String UNKNOWN_MODE = "Unknown Mode";

    public static final String TX = "TX";
    public static final String RX = "RX";
    public static final String TXRX = "TXRX";
    public static final String OPENROADM_MODE_PREFIX = "OR";

    public static final String PHTNC_MEDIA_OTS = "PHOTONIC_MEDIA_OTS";

    /**
     * Defining string constants required for supporting Openconfig XPDRS.
     */
    public static final String CHASSIS = "CHASSIS";
    public static final String OPERATINGSYSTEM = "OPERATING_SYSTEM";
    public static final String LINECARD = "LINECARD";
    public static final String PORT = "PORT";
    public static final String TERMINALCLIENT = "TERMINAL_CLIENT";
    public static final String TERMINALLINE = "TERMINAL_LINE";
    public static final String TRANSCEIVER = "TRANSCEIVER";
    public static final String BIDIRECTIONAL = "bidirectional";
    public static final String XPDR_MCPROFILE = "XPDR-mcprofile";
    public static final String SWITCH = "switch";
    public static final String PROT_100GE = "PROT_100GE";
    public static final String LOGICAL_CHANNEL = "logical-channel-";
    public static final String OPTICALCHANNEL = "OPTICAL_CHANNEL";

    public static final Map<String, Uint64> SERVICE_TYPE_RATE = Map.ofEntries(
        entry(StringConstants.SERVICE_TYPE_1GE, Uint64.valueOf(1)),
        entry(StringConstants.SERVICE_TYPE_10GE, Uint64.valueOf(10)),
        entry(StringConstants.SERVICE_TYPE_100GE_T, Uint64.valueOf(100)),
        entry(StringConstants.SERVICE_TYPE_100GE_S, Uint64.valueOf(100)),
        entry(StringConstants.SERVICE_TYPE_100GE_M, Uint64.valueOf(100)),
        entry(StringConstants.SERVICE_TYPE_OTU4, Uint64.valueOf(100)),
        entry(StringConstants.SERVICE_TYPE_ODU4, Uint64.valueOf(100)),
        entry(StringConstants.SERVICE_TYPE_400GE, Uint64.valueOf(400)),
        entry(StringConstants.SERVICE_TYPE_800GE, Uint64.valueOf(800)),
        entry(StringConstants.SERVICE_TYPE_OTUC4, Uint64.valueOf(400)),
        entry(StringConstants.SERVICE_TYPE_OTUC3, Uint64.valueOf(300)),
        entry(StringConstants.SERVICE_TYPE_OTUC2, Uint64.valueOf(200)));

    private static final Map<String, FiberType> FIBER_TYPES_TABLE = Map.ofEntries(
        entry("SMF", FiberType.Smf),
        entry("G652", FiberType.Smf),
        entry("STANDARD", FiberType.Smf),
        entry("G653", FiberType.Dsf),
        entry("DSF", FiberType.Dsf),
        entry("G655", FiberType.NzDsf),
        entry("ELEAF", FiberType.Eleaf),
        entry("OLEAF", FiberType.Oleaf),
        entry("TW", FiberType.Truewave),
        entry("TRUEWAVE", FiberType.Truewave),
        entry("TRUEWAVECLASSIC", FiberType.Truewavec),
        entry("TWC", FiberType.Truewavec),
        entry("G654", FiberType.Ull),
        entry("ULL", FiberType.Ull));

    private static final Map<CAPACITYUNIT, Double> CAPICITY_UNIT_MULTIPLIER_TO_GBPS = Map.ofEntries(
        entry(CAPACITYUNITBPS.VALUE, Double.valueOf(1E-9)),
        entry(CAPACITYUNITKBPS.VALUE, Double.valueOf(1E-6)),
        entry(CAPACITYUNITMBPS.VALUE, Double.valueOf(1E-3)),
        entry(CAPACITYUNITGBPS.VALUE, Double.valueOf(1)),
        entry(CAPACITYUNITTBPS.VALUE, Double.valueOf(1E3))
        );

    private StringConstants() {
        // hiding the default constructor
    }

    public static FiberType getNormalizedFiberType(String fiberType) {
        String normalizedFiberType = fiberType.trim().toUpperCase(Locale.ENGLISH)
            .replace(".","")
            .replace("-","");
        return FIBER_TYPES_TABLE.get(normalizedFiberType);
    }


    public static Double getCapacityUnitGbpsMultiplier(CAPACITYUNIT unit) {
        // In case unit is null consider GBPS as the default unit
        return unit == null ? Double.valueOf(1) : CAPICITY_UNIT_MULTIPLIER_TO_GBPS.get(unit);
    }
}
