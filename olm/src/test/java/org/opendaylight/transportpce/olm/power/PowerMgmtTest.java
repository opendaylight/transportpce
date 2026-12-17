/*
 * Copyright © 2018 Orange, Inc. and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.olm.power;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.opendaylight.transportpce.common.crossconnect.CrossConnect;
import org.opendaylight.transportpce.common.crossconnect.CrossConnectImpl;
import org.opendaylight.transportpce.common.device.DeviceTransactionManager;
import org.opendaylight.transportpce.common.mapping.PortMapping;
import org.opendaylight.transportpce.common.network.NetworkTransactionService;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigInterfacesException;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigPortConfiguration;
import org.opendaylight.transportpce.common.openroadminterfaces.OpenRoadmInterfaceException;
import org.opendaylight.transportpce.common.openroadminterfaces.OpenRoadmInterfaces;
import org.opendaylight.transportpce.olm.util.OlmPowerServiceRpcImplUtil;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.olm.rev210618.ServicePowerSetupInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.olm.rev210618.ServicePowerTurndownInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.OpenconfigNodeVersion;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.OpenroadmNodeVersion;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.Mapping;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.MappingBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.mapping.OpenconfigInfoBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.types.rev181019.OpticalControlMode;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.types.rev181019.RatioDB;
import org.opendaylight.yang.gen.v1.http.org.openroadm.device.rev181019.interfaces.grp.Interface;
import org.opendaylight.yang.gen.v1.http.org.openroadm.device.rev181019.interfaces.grp.InterfaceBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.optical.channel.interfaces.rev181019.Interface1Builder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.optical.channel.interfaces.rev181019.och.container.OchBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.optical.transport.interfaces.rev181019.ots.container.OtsBuilder;
import org.opendaylight.yangtools.yang.common.Decimal64;

class PowerMgmtTest {
    private OpenRoadmInterfaces openRoadmInterfaces;
    private CrossConnect crossConnect;
    private DeviceTransactionManager deviceTransactionManager;
    private NetworkTransactionService networkTransactionService;
    private PortMapping portMapping;
    private PowerMgmt powerMgmt;
    private OpenConfigPortConfiguration openConfigPortConfiguration;

    @BeforeEach
    void setUp() {
        this.openRoadmInterfaces = mock(OpenRoadmInterfaces.class);
        this.crossConnect = mock((CrossConnectImpl.class));
        this.deviceTransactionManager = mock(DeviceTransactionManager.class);
        this.networkTransactionService = mock(NetworkTransactionService.class);
        this.portMapping = mock(PortMapping.class);
        this.powerMgmt = new PowerMgmtImpl(this.openRoadmInterfaces, this.crossConnect,
                this.deviceTransactionManager, this.networkTransactionService, this.portMapping, 1000, 1000);

        this.openConfigPortConfiguration = mock(OpenConfigPortConfiguration.class);
        when(this.openConfigPortConfiguration.getOpenConfigVersion()).thenReturn("2.0.0");
        when(this.openConfigPortConfiguration.getPortPowerParameters(anyString()))
                .thenReturn(Map.of("MaxTx", 2.0, "MinTx", -5.0));

        injectOpenConfigPortConfigurations(List.of(this.openConfigPortConfiguration));
    }

    private void injectOpenConfigPortConfigurations(List<OpenConfigPortConfiguration> configurations) {
        try {
            java.lang.reflect.Field field =
                    PowerMgmtImpl.class.getDeclaredField("openConfigPortConfigurations");
            field.setAccessible(true);
            field.set(this.powerMgmt, new java.util.concurrent.CopyOnWriteArrayList<>(configurations));
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new AssertionError("Failed to inject mock OpenConfigPortConfiguration", e);
        }
    }

    @Test
    void testSetPowerWhenMappingReturnNull() {
        when(this.portMapping.getNode(anyString())).thenReturn(null);
        boolean output = this.powerMgmt.setPower(OlmPowerServiceRpcImplUtil.getServicePowerSetupInput());
        assertFalse(output);
    }

    @Test
    void testSetPowerForTransponderAEnd() throws OpenRoadmInterfaceException {
        when(this.portMapping.getNode("xpdr-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeTpdr("xpdr-A", OpenroadmNodeVersion._221,
                    List.of("network-A")));
        when(this.portMapping.getNode("roadm-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("roadm-A", OpenroadmNodeVersion._221,
                    List.of("srg1-A", "deg2-A")));
        Interface interfOch = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(new Interface1Builder()
                        .setOch(new OchBuilder().build())
                        .build())
                .build();
        when(this.openRoadmInterfaces.getInterface(matches("xpdr-A"), anyString())).thenReturn(Optional.of(interfOch));
        Interface interfOts = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(
                        new org.opendaylight.yang.gen.v1.http.org.openroadm.optical.transport.interfaces.rev181019
                                .Interface1Builder()
                                .setOts(new OtsBuilder()
                                        .setSpanLossTransmit(new RatioDB(Decimal64.valueOf(3, 6)))
                                        .build())
                                .build())
                .build();
        when(this.openRoadmInterfaces.getInterface(matches("roadm-A"), anyString())).thenReturn(Optional.of(interfOts));
        MockedStatic<PowerMgmtVersion221> pmv221 = mockStatic(PowerMgmtVersion221.class);
        pmv221.when(() -> PowerMgmtVersion221.setTransponderPower(anyString(), anyString(), any(), any(), any()))
                .thenReturn(true);
        Map<String, Double> powerRangeMap = new HashMap<>();
        powerRangeMap.put("MaxTx", 0.1);
        powerRangeMap.put("MinTx", -5.1);
        pmv221.when(() -> PowerMgmtVersion221.getXponderPowerRange(anyString(), anyString(), anyString(), any()))
                .thenReturn(powerRangeMap);
        when(this.crossConnect.setPowerLevel(anyString(), anyString(), any(), anyString())).thenReturn(true);

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil.getServicePowerSetupInputForTransponder();
        boolean result = this.powerMgmt.setPower(input);
        assertTrue(result);
    }

    @Test
    void testSetPowerForTransponderZEnd() {
        when(this.portMapping.getNode("xpdr-C"))
            .thenReturn(OlmPowerServiceRpcImplUtil
                .getMappingNodeTpdr("xpdr-C", OpenroadmNodeVersion._221, List.of("client-C")));

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOneNode("xpdr-C", "network-C", "client-C");
        boolean result = this.powerMgmt.setPower(input);
        assertTrue(result);
    }

    @Test
    void testSetPowerForRoadmAEnd() throws OpenRoadmInterfaceException {
        when(this.portMapping.getNode("roadm-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("roadm-A", OpenroadmNodeVersion._221,
                        List.of("srg1-A", "deg2-A")));
        when(this.deviceTransactionManager.getDataFromDevice(anyString(), any(), any(), anyLong(), any()))
            .thenReturn(Optional.empty());
        Interface interfOts = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(
                        new org.opendaylight.yang.gen.v1.http.org.openroadm.optical.transport.interfaces.rev181019
                            .Interface1Builder()
                    .setOts(new OtsBuilder()
                            .setSpanLossTransmit(new RatioDB(Decimal64.valueOf(3, 6)))
                            .build())
                    .build())
                .build();
        when(this.openRoadmInterfaces.getInterface(anyString(), anyString())).thenReturn(Optional.of(interfOts));
        when(this.crossConnect.setPowerLevel(anyString(), anyString(), any(), anyString())).thenReturn(true);

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOneNode("roadm-A", "srg1-A", "deg2-A");
        boolean result = this.powerMgmt.setPower(input);
        assertTrue(result);
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-A"), matches(OpticalControlMode.Power.getName()),
                    eq(Decimal64.valueOf(2, -3)), matches("srg1-A-deg2-A-761:768"));
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-A"), matches(OpticalControlMode.GainLoss.getName()),
                    eq(Decimal64.valueOf(2, -3)), matches("srg1-A-deg2-A-761:768"));
    }

    @Test
    void testSetPowerForRoadmZEnd() {
        when(this.portMapping.getNode("roadm-C"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("roadm-C", OpenroadmNodeVersion._221,
                    List.of("deg1-C", "srg1-C")));
        when(this.deviceTransactionManager.getDataFromDevice(anyString(), any(), any(), anyLong(), any()))
            .thenReturn(Optional.empty());
        when(this.crossConnect.setPowerLevel(anyString(), anyString(), any(), anyString())).thenReturn(true);

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOneNode("roadm-C", "deg1-C", "srg1-C");
        boolean result = this.powerMgmt.setPower(input);
        assertTrue(result);
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-C"), matches(OpticalControlMode.Power.getName()), isNull(),
                    matches("deg1-C-srg1-C-761:768"));
    }

    @Test
    void testSetPowerForTransponderWhenNoTransponderPort() throws OpenRoadmInterfaceException {
        when(this.portMapping.getNode("xpdr-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeTpdr("xpdr-A", OpenroadmNodeVersion._221,
                    List.of("network-A")));
        when(this.portMapping.getNode("roadm-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("roadm-A", OpenroadmNodeVersion._221,
                    List.of("srg1-A", "deg2-A")));
        Interface interfOch = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(new Interface1Builder()
                        .setOch(new OchBuilder().build())
                        .build())
                .build();
        when(this.openRoadmInterfaces.getInterface(matches("xpdr-A"), anyString())).thenReturn(Optional.of(interfOch));
        Interface interfOts = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(
                        new org.opendaylight.yang.gen.v1.http.org.openroadm.optical.transport.interfaces.rev181019
                                .Interface1Builder()
                                .setOts(new OtsBuilder()
                                        .setSpanLossTransmit(new RatioDB(Decimal64.valueOf(3, 6)))
                                        .build())
                                .build())
                .build();
        when(this.openRoadmInterfaces.getInterface(matches("roadm-A"), anyString())).thenReturn(Optional.of(interfOts));
        try (MockedStatic<PowerMgmtVersion221> pmv221 = mockStatic(PowerMgmtVersion221.class)) {
            pmv221.when(() -> PowerMgmtVersion221.setTransponderPower(anyString(), anyString(),
                            any(), any(), any()))
                    .thenReturn(true);
            pmv221.when(() -> PowerMgmtVersion221.getXponderPowerRange(anyString(), anyString(),
                            anyString(), any()))
                    .thenReturn(new HashMap<>());

            when(this.crossConnect
                    .setPowerLevel(anyString(), anyString(), any(), anyString()))
                .thenReturn(true);


            ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil.getServicePowerSetupInputForTransponder();
            boolean result = this.powerMgmt.setPower(input);
            assertTrue(result);
            pmv221.verify(() -> PowerMgmtVersion221.setTransponderPower(matches("xpdr-A"),
                    anyString(), eq(new BigDecimal("-5")), any(), any()));
            verify(this.crossConnect, times(1))
                .setPowerLevel(matches("roadm-A"), matches(OpticalControlMode.GainLoss.getName()),
                        eq(Decimal64.valueOf(2, -3)), matches("srg1-A-deg2-A-761:768"));
        }
    }

    @Test
    void testSetPowerForTransponderAEndWithRoadmPort() throws OpenRoadmInterfaceException {
        when(this.portMapping.getNode("xpdr-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeTpdr("xpdr-A", OpenroadmNodeVersion._221,
                    List.of("network-A")));
        when(this.portMapping.getNode("roadm-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("roadm-A", OpenroadmNodeVersion._221,
                    List.of("srg1-A", "deg2-A")));
        Interface interfOch = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(new Interface1Builder()
                        .setOch(new OchBuilder().build())
                        .build())
                .build();
        when(this.openRoadmInterfaces.getInterface(matches("xpdr-A"), anyString())).thenReturn(Optional.of(interfOch));
        Interface interfOts = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(
                        new org.opendaylight.yang.gen.v1.http.org.openroadm.optical.transport.interfaces.rev181019
                                .Interface1Builder()
                                .setOts(new OtsBuilder()
                                        .setSpanLossTransmit(new RatioDB(Decimal64.valueOf(3, 6)))
                                        .build())
                                .build())
                .build();
        when(this.openRoadmInterfaces.getInterface(matches("roadm-A"), anyString())).thenReturn(Optional.of(interfOts));
        try (MockedStatic<PowerMgmtVersion221> pmv221 = mockStatic(PowerMgmtVersion221.class)) {

            pmv221.when(() -> PowerMgmtVersion221.setTransponderPower(anyString(), anyString(), any(), any(), any()))
                    .thenReturn(true);
            Map<String, Double> powerRangeMapTpdrTx = new HashMap<>();
            powerRangeMapTpdrTx.put("MaxTx", 0.1);
            powerRangeMapTpdrTx.put("MinTx", -5.1);
            pmv221.when(() -> PowerMgmtVersion221.getXponderPowerRange(anyString(), anyString(), anyString(), any()))
                    .thenReturn(powerRangeMapTpdrTx);
            Map<String, Double> powerRangeMapSrgRx = new HashMap<>();
            powerRangeMapSrgRx.put("MaxRx", -4.2);
            powerRangeMapSrgRx.put("MinRx", -22.2);
            pmv221.when(() -> PowerMgmtVersion221.getSRGRxPowerRange(anyString(), anyString(), any(), anyString(),
                        anyString()))
                    .thenReturn(powerRangeMapSrgRx);
            when(this.crossConnect.setPowerLevel(anyString(), anyString(), any(), anyString())).thenReturn(true);

            ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil.getServicePowerSetupInputForTransponder();
            boolean result = this.powerMgmt.setPower(input);
            assertTrue(result);
            pmv221.verify(() -> PowerMgmtVersion221.setTransponderPower(matches("xpdr-A"),
                    anyString(), eq(new BigDecimal("-4.20000000000000017763568394002504646778106689453125")),
                    any(), any()));
        }
    }

    @Test
    void testSetPowerWithoutNode() {
        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil.getServicePowerSetupInputWthoutNode();
        boolean result = this.powerMgmt.setPower(input);
        assertFalse(result);
        verifyNoInteractions(this.crossConnect);
    }

    @Test
    void testSetPowerForBadNodeType() {
        when(this.portMapping.getNode("ila node")).thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeIla());

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOneNode("ila node", "rx-port", "tx-port");
        boolean result = this.powerMgmt.setPower(input);
        assertTrue(result);
        verifyNoInteractions(this.crossConnect);
        verifyNoInteractions(this.openRoadmInterfaces);
    }


    @Test
    void testPowerTurnDownWhenSuccess() {
        when(this.crossConnect
                .setPowerLevel(anyString(), anyString(), any(), anyString()))
            .thenReturn(true);
        ServicePowerTurndownInput input = OlmPowerServiceRpcImplUtil.getServicePowerTurndownInput();
        boolean result = this.powerMgmt.powerTurnDown(input);
        assertTrue(result);
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-C"), matches(OpticalControlMode.Off.getName()), isNull(), anyString());
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-A"), matches(OpticalControlMode.Power.getName()),
                    eq(Decimal64.valueOf(2, -60)), anyString());
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-A"), matches(OpticalControlMode.Off.getName()), isNull(), anyString());
    }

    @Test
    void testPowerTurnDownWhenFailure() {
        when(this.crossConnect.setPowerLevel(anyString(), anyString(), any(), anyString())).thenReturn(false);
        ServicePowerTurndownInput input = OlmPowerServiceRpcImplUtil.getServicePowerTurndownInput();
        boolean result = this.powerMgmt.powerTurnDown(input);
        assertFalse(result);
        verify(this.crossConnect, times(2))
                .setPowerLevel(anyString(), any(), any(), anyString());
    }

    @Test
    void testSetPowerForRoadmAEndGainLossFailure() throws OpenRoadmInterfaceException {
        when(this.portMapping.getNode("roadm-A"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("roadm-A", OpenroadmNodeVersion._221,
                        List.of("srg1-A", "deg2-A")));
        when(this.deviceTransactionManager.getDataFromDevice(anyString(), any(), any(), anyLong(), any()))
            .thenReturn(Optional.empty());
        Interface interfOts = new InterfaceBuilder()
                .setName("interface name")
                .addAugmentation(
                        new org.opendaylight.yang.gen.v1.http.org.openroadm.optical.transport.interfaces.rev181019
                            .Interface1Builder()
                    .setOts(new OtsBuilder()
                            .setSpanLossTransmit(new RatioDB(Decimal64.valueOf(3, 6)))
                            .build())
                    .build())
                .build();
        when(this.crossConnect.setPowerLevel(anyString(), matches(OpticalControlMode.Power.getName()),any(),
                anyString()))
            .thenReturn(true);
        when(this.openRoadmInterfaces.getInterface(anyString(), anyString())).thenReturn(Optional.of(interfOts));
        when(this.crossConnect.setPowerLevel(anyString(), matches(OpticalControlMode.GainLoss.getName()),any(),
                anyString()))
            .thenReturn(false);
        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOneNode("roadm-A", "srg1-A", "deg2-A");
        boolean result = this.powerMgmt.setPower(input);
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-A"), matches(OpticalControlMode.Power.getName()),
                    eq(Decimal64.valueOf(2, -3)), matches("srg1-A-deg2-A-761:768"));
        verify(this.crossConnect, times(1))
            .setPowerLevel(matches("roadm-A"), matches(OpticalControlMode.GainLoss.getName()),
                    eq(Decimal64.valueOf(2, -3)), matches("srg1-A-deg2-A-761:768"));
        assertFalse(result);
    }

    @Test
    void testSetPowerForOpenConfigTransponderAEnd() throws OpenConfigInterfacesException {
        Set<String> opticalChannels = new HashSet<>();
        opticalChannels.add("qsfp-opt-1-1");
        Set<String> operationalModes = new HashSet<>();
        operationalModes.add("4308");

        when(this.portMapping.getNode("xpdr-OC"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeTpdrOpenConfig("xpdr-OC",
                    OpenconfigNodeVersion._200, List.of("network-OC"),
                    opticalChannels, operationalModes));
        when(this.portMapping.getNode("next-node"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("next-node",
                    OpenroadmNodeVersion._221, List.of("srg1")));

        Mapping portMap = new MappingBuilder()
                .setLogicalConnectionPoint("network-OC")
                .setSupportingCircuitPackName("circuit pack")
                .setSupportingPort("port")
                .setOpenconfigInfo(new OpenconfigInfoBuilder()
                        .setSupportedOpticalChannels(opticalChannels)
                        .build())
                .build();
        when(this.portMapping.getMapping("xpdr-OC", "network-OC")).thenReturn(portMap);

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOpenConfigTransponder();
        boolean result = this.powerMgmt.setPower(input);
        assertTrue(result);

        verify(this.openConfigPortConfiguration, times(1))
                .configureTargetOutputPower(matches("xpdr-OC"), any(), any());
    }

    @Test
    void testSetPowerForOpenConfigTransponderOc560() throws OpenConfigInterfacesException {
        Set<String> opticalChannels = new HashSet<>();
        opticalChannels.add("qsfp-opt-1-1");
        Set<String> operationalModes = new HashSet<>();
        operationalModes.add("4308");

        when(this.portMapping.getNode("xpdr-OC"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeTpdrOpenConfig("xpdr-OC",
                    OpenconfigNodeVersion._560, List.of("network-OC"),
                    opticalChannels, operationalModes));
        when(this.portMapping.getNode("next-node"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("next-node",
                    OpenroadmNodeVersion._221, List.of("srg1")));

        Mapping portMap = new MappingBuilder()
                .setLogicalConnectionPoint("network-OC")
                .setSupportingCircuitPackName("circuit pack")
                .setSupportingPort("port")
                .setOpenconfigInfo(new OpenconfigInfoBuilder()
                        .setSupportedOpticalChannels(opticalChannels)
                        .build())
                .build();
        when(this.portMapping.getMapping("xpdr-OC", "network-OC")).thenReturn(portMap);

        OpenConfigPortConfiguration oc560PortConfig = mock(OpenConfigPortConfiguration.class);
        when(oc560PortConfig.getOpenConfigVersion()).thenReturn("5.6.0");
        when(oc560PortConfig.getPortPowerParameters(anyString())).thenReturn(Map.of("MaxTx", 1.5, "MinTx", -8.5));
        injectOpenConfigPortConfigurations(List.of(this.openConfigPortConfiguration, oc560PortConfig));

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOpenConfigTransponder();
        assertTrue(this.powerMgmt.setPower(input));

        verify(oc560PortConfig, times(1)).configureTargetOutputPower(matches("xpdr-OC"), any(), any());
        verify(this.openConfigPortConfiguration, never()).configureTargetOutputPower(anyString(), any(), any());
    }

    @Test
    void testSetPowerForOpenConfigTransponderWithNullPowerRange() throws OpenConfigInterfacesException {
        Set<String> opticalChannels = new HashSet<>();
        opticalChannels.add("qsfp-opt-1-1");
        Set<String> operationalModes = new HashSet<>();
        operationalModes.add("4308");

        when(this.portMapping.getNode("xpdr-OC"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeTpdrOpenConfig("xpdr-OC",
                    OpenconfigNodeVersion._200, List.of("network-OC"),
                    opticalChannels, operationalModes));
        when(this.portMapping.getNode("next-node"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("next-node",
                    OpenroadmNodeVersion._221, List.of("srg1")));

        Mapping portMap = new MappingBuilder()
                .setLogicalConnectionPoint("network-OC")
                .setSupportingCircuitPackName("circuit pack")
                .setSupportingPort("port")
                .setOpenconfigInfo(new OpenconfigInfoBuilder()
                        .setSupportedOpticalChannels(opticalChannels)
                        .build())
                .build();
        when(this.portMapping.getMapping("xpdr-OC", "network-OC")).thenReturn(portMap);

        OpenConfigPortConfiguration mockPortConfig = mock(OpenConfigPortConfiguration.class);
        when(mockPortConfig.getOpenConfigVersion()).thenReturn("2.0.0");
        when(mockPortConfig.getPortPowerParameters(anyString())).thenReturn(null);
        injectOpenConfigPortConfigurations(List.of(mockPortConfig));

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOpenConfigTransponder();
        boolean result = this.powerMgmt.setPower(input);
        assertFalse(result);

        verify(mockPortConfig, never()).configureTargetOutputPower(anyString(), any(), any());
    }

    @Test
    void testSetPowerForOpenConfigTransponderConfigureComponentFailure()
            throws OpenConfigInterfacesException {
        Set<String> opticalChannels = new HashSet<>();
        opticalChannels.add("qsfp-opt-1-1");
        Set<String> operationalModes = new HashSet<>();
        operationalModes.add("4308");

        when(this.portMapping.getNode("xpdr-OC"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeTpdrOpenConfig("xpdr-OC",
                    OpenconfigNodeVersion._200, List.of("network-OC"),
                    opticalChannels, operationalModes));
        when(this.portMapping.getNode("next-node"))
            .thenReturn(OlmPowerServiceRpcImplUtil.getMappingNodeRdm("next-node",
                    OpenroadmNodeVersion._221, List.of("srg1")));

        Mapping portMap = new MappingBuilder()
                .setLogicalConnectionPoint("network-OC")
                .setSupportingCircuitPackName("circuit pack")
                .setSupportingPort("port")
                .setOpenconfigInfo(new OpenconfigInfoBuilder()
                        .setSupportedOpticalChannels(opticalChannels)
                        .build())
                .build();
        when(this.portMapping.getMapping("xpdr-OC", "network-OC")).thenReturn(portMap);

        org.mockito.Mockito.doThrow(
                new OpenConfigInterfacesException("Configuration failed"))
                .when(this.openConfigPortConfiguration)
                .configureTargetOutputPower(anyString(), any(), any());

        ServicePowerSetupInput input = OlmPowerServiceRpcImplUtil
                .getServicePowerSetupInputForOpenConfigTransponder();
        boolean result = this.powerMgmt.setPower(input);
        assertFalse(result);

        verify(this.openConfigPortConfiguration, times(1))
                .configureTargetOutputPower(matches("xpdr-OC"), any(), any());
    }

}
