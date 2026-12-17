/*
 * Copyright © 2020 NTT and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.renderer.provisiondevice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.opendaylight.transportpce.common.crossconnect.CrossConnect;
import org.opendaylight.transportpce.common.device.DeviceTransactionManager;
import org.opendaylight.transportpce.common.mapping.MappingUtils;
import org.opendaylight.transportpce.common.mapping.PortMapping;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigInterfacesException;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigProvisioning;
import org.opendaylight.transportpce.common.openroadminterfaces.OpenRoadmInterfaces;
import org.opendaylight.transportpce.renderer.openconfiginterface.OpenConfigProvisioningRegistry;
import org.opendaylight.transportpce.renderer.rpcs.OtnServicePathImpl;
import org.opendaylight.transportpce.test.AbstractTest;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.transport.types.rev230208.AdminStateType;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.device.renderer.rev260212.Action;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.device.renderer.rev260212.OtnServicePathInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.device.renderer.rev260212.OtnServicePathInputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.Mapping;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.MappingBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.MappingKey;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.mapping.OpenconfigInfoBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.common.types.rev260707.link.tp.LinkTp;
import org.opendaylight.yang.gen.v1.http.org.transportpce.common.types.rev260707.otn.renderer.nodes.Nodes;
import org.opendaylight.yang.gen.v1.http.org.transportpce.common.types.rev260707.otn.renderer.nodes.NodesBuilder;
import org.opendaylight.yangtools.yang.common.Uint32;

@ExtendWith(MockitoExtension.class)
public class OtnDeviceRendererServiceImplTest  extends AbstractTest {

    @Mock
    private CrossConnect crossConnect;
    @Mock
    private OpenRoadmInterfaces openRoadmInterfaces;
    @Mock
    DeviceTransactionManager deviceTransactionManager;
    @Mock
    private MappingUtils mappingUtils;
    private final PortMapping portMapping = mock(PortMapping.class);
    private final OpenConfigProvisioningRegistry openConfigProvisioningRegistry =
            mock(OpenConfigProvisioningRegistry.class);
    private OtnDeviceRendererServiceImpl otnDeviceRendererServiceImplTest;

    private OtnServicePathInput inputFor800Ge(Action operation) {
        return new OtnServicePathInputBuilder().setServiceFormat("Ethernet").setServiceRate(Uint32.valueOf(800))
                .setOperation(operation).setNodes(List.of(new NodesBuilder().setNodeId("node1")
                        .setClientTp("XPDR1-CLIENT1").setNetworkTp("XPDR1-NETWORK1").build())).build();
    }

    @Test
    void rejects800GeRpcCreateAndDelete() throws Exception {
        var renderer = new OtnDeviceRendererServiceImpl(crossConnect, openRoadmInterfaces, deviceTransactionManager,
                mappingUtils, portMapping, openConfigProvisioningRegistry);
        var rpc = new OtnServicePathImpl(renderer);
        for (Action action : List.of(Action.Create, Action.Delete)) {
            var result = rpc.invoke(inputFor800Ge(action)).get().getResult();
            assertFalse(result.getSuccess());
            assertEquals("Unsupported service format Ethernet and rate 800", result.getResult());
        }
        verify(openConfigProvisioningRegistry, never()).getService(anyString());
    }

    @Test
    void rejectsUnsupportedEthernetRateExplicitly() throws Exception {
        var renderer = new OtnDeviceRendererServiceImpl(crossConnect, openRoadmInterfaces, deviceTransactionManager,
                mappingUtils, portMapping, openConfigProvisioningRegistry);
        var input = new OtnServicePathInputBuilder(inputFor800Ge(Action.Create))
                .setServiceRate(Uint32.valueOf(400)).build();
        var result = new OtnServicePathImpl(renderer).invoke(input).get().getResult();
        assertFalse(result.getSuccess());
        assertTrue(result.getResult().contains("400"));
        verify(openConfigProvisioningRegistry, never()).getService(anyString());
    }

    @Test
    public void disableOpenConfigClientTest() throws OpenConfigInterfacesException {
        otnDeviceRendererServiceImplTest = new OtnDeviceRendererServiceImpl(crossConnect, openRoadmInterfaces,
                deviceTransactionManager, mappingUtils, portMapping, openConfigProvisioningRegistry);
        when(portMapping.getMapping(anyString(), anyString())).thenReturn(getMappingTestData());
        when(mappingUtils.getOpenConfigVersion("node1")).thenReturn("2.0.0");

        OpenConfigProvisioning mockService = mock(OpenConfigProvisioning.class);
        when(openConfigProvisioningRegistry.getService("2.0.0")).thenReturn(mockService);
        when(mockService.configurePortAdminState(anyString(), anyString(), any()))
                .thenReturn(new HashSet<>());

        Nodes node = new NodesBuilder().setNodeId("node1").setClientTp("XPDR1-CLIENT1").build();
        ConcurrentLinkedQueue<String> results = new ConcurrentLinkedQueue<>();
        LinkTp linkTp = otnDeviceRendererServiceImplTest.disableOpenConfigClient(node,
                new AtomicBoolean(true), results);
        assertEquals("XPDR1-CLIENT1", linkTp.getTpId());
        assertTrue(results.contains("successfully disabled entities on node node1!"));
    }

    @Test
    public void disableOpenConfigClientFailureTest() throws OpenConfigInterfacesException {
        otnDeviceRendererServiceImplTest = new OtnDeviceRendererServiceImpl(crossConnect, openRoadmInterfaces,
                deviceTransactionManager, mappingUtils, portMapping, openConfigProvisioningRegistry);
        when(portMapping.getMapping(anyString(), anyString())).thenReturn(getMappingTestData());
        when(mappingUtils.getOpenConfigVersion("node1")).thenReturn("2.0.0");

        OpenConfigProvisioning mockService = mock(OpenConfigProvisioning.class);
        when(openConfigProvisioningRegistry.getService("2.0.0")).thenReturn(mockService);
        when(mockService.configurePortAdminState(anyString(), anyString(), any()))
                .thenThrow(new OpenConfigInterfacesException("failed"));

        Nodes node = new NodesBuilder().setNodeId("node1").setClientTp("XPDR1-CLIENT1").build();
        ConcurrentLinkedQueue<String> results = new ConcurrentLinkedQueue<>();
        LinkTp linkTp = otnDeviceRendererServiceImplTest.disableOpenConfigClient(node,
                new AtomicBoolean(true), results);
        assertEquals("XPDR1-CLIENT1", linkTp.getTpId());
        assertTrue(results.contains("Failed to disable entities on node node1!"));
    }

    @Test
    public void disableOpenConfig560ClientUses560Service() throws OpenConfigInterfacesException {
        otnDeviceRendererServiceImplTest = new OtnDeviceRendererServiceImpl(crossConnect, openRoadmInterfaces,
                deviceTransactionManager, mappingUtils, portMapping, openConfigProvisioningRegistry);
        when(portMapping.getMapping(anyString(), anyString())).thenReturn(getMappingTestData());
        when(mappingUtils.getOpenConfigVersion("node1")).thenReturn("5.6.0");
        OpenConfigProvisioning service = mock(OpenConfigProvisioning.class);
        when(openConfigProvisioningRegistry.getService("5.6.0")).thenReturn(service);

        Nodes node = new NodesBuilder().setNodeId("node1").setClientTp("XPDR1-CLIENT1").build();
        AtomicBoolean success = new AtomicBoolean(true);
        otnDeviceRendererServiceImplTest.disableOpenConfigClient(node, success, new ConcurrentLinkedQueue<>());
        assertTrue(success.get());
        verify(service).configurePortAdminState("node1", "XPDR1-CLIENT1", AdminStateType.DISABLED);
    }

    @Test
    public void disableOpenConfigClientFailsWhenVersionIsUnknown() {
        otnDeviceRendererServiceImplTest = new OtnDeviceRendererServiceImpl(crossConnect, openRoadmInterfaces,
                deviceTransactionManager, mappingUtils, portMapping, openConfigProvisioningRegistry);
        Nodes node = new NodesBuilder().setNodeId("node1").setClientTp("XPDR1-CLIENT1").build();
        AtomicBoolean success = new AtomicBoolean(true);
        ConcurrentLinkedQueue<String> results = new ConcurrentLinkedQueue<>();
        otnDeviceRendererServiceImplTest.disableOpenConfigClient(node, success, results);
        assertFalse(success.get());
        assertTrue(results.contains("Failed to disable entities on node node1!"));
    }

    private Mapping getMappingTestData() {
        OpenconfigInfoBuilder openconfigInfoBuilder = new OpenconfigInfoBuilder();
        HashSet<String> opticalChannels = new HashSet<>();
        opticalChannels.add("qsfp-opt-1-1");
        HashSet<String> supportedInterfaces = new HashSet<>();
        supportedInterfaces.add("logical-channel-23300101");
        Mapping mapping = new MappingBuilder().withKey(new MappingKey("XPDR1-CLIENT1"))
                .setLogicalConnectionPoint("XPDR1-CLIENT1")
                .setSupportingCircuitPackName("qsfp-transceiver-1")
                .setSupportingPort("qsfp-1")
                .setOpenconfigInfo(openconfigInfoBuilder.setSupportedOpticalChannels(opticalChannels).build())
                .setOpenconfigInfo(openconfigInfoBuilder.setSupportedInterfaces(supportedInterfaces).build()).build();
        return mapping;
    }
}
