/*
 * Copyright © 2026 Orange and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.oc560.mapping;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.opendaylight.mdsal.common.api.LogicalDatastoreType;
import org.opendaylight.transportpce.common.Timeouts;
import org.opendaylight.transportpce.common.device.DeviceTransactionManager;
import org.opendaylight.transportpce.common.mapping.PortMapping;
import org.opendaylight.transportpce.common.metadata.OCMetaDataTransaction;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceConfiguration;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigInterfacesException;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigProvisioning;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.OpenconfigPlatformData;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.Components;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.components.Component;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.components.ComponentBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver.rev251211.physical.channel.top.PhysicalChannelsBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver.rev251211.physical.channel.top.physical.channels.ChannelKey;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver.rev251211.port.transceiver.top.TransceiverBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.Component1Builder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.OpenconfigTerminalDeviceData;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.device.top.TerminalDevice;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.logical.channel.top.logical.channels.Channel;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.logical.channel.top.logical.channels.ChannelBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.optical.channel.top.OpticalChannelBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.optical.channel.top.optical.channel.ConfigBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.transport.types.rev250812.AdminStateType;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.transport.types.rev250812.FrequencyType;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.device.renderer.rev260212.ServicePathInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.portmapping.rev260908.mapping.Mapping;
import org.opendaylight.yangtools.binding.DataObjectIdentifier;
import org.opendaylight.yangtools.yang.common.Uint16;
import org.opendaylight.yangtools.yang.common.Uint32;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OSGI service implementing the version-agnostic OpenConfig configuration for OpenConfig 5.6.0 nodes.
 * Admin state is carried by the terminal-device logical channels bound to the port (client: ingress transceiver,
 * line: optical-channel assignment), not by the platform port. Network optical channel (operational mode,
 * central frequency) and tx-laser (physical channels discovered on the transceiver) are implemented;
 * client optical channels and client interfaces are not supported yet and fail explicitly.
 */
@org.osgi.service.component.annotations.Component(service = OpenConfigProvisioning.class,
        property = "openconfig.version=5.6.0")
public final class OpenConfigProvisioningOC560 implements OpenConfigProvisioning {

    private static final Logger LOG = LoggerFactory.getLogger(OpenConfigProvisioningOC560.class);
    private static final String VERSION = "5.6.0";

    private final PortMapping portMapping;
    private final OpenConfigDeviceConfiguration openConfigDeviceConfiguration;
    private final DeviceTransactionManager deviceTransactionManager;
    private final OCMetaDataTransaction ocMetaDataTransaction;

    @Activate
    public OpenConfigProvisioningOC560(
            @Reference PortMapping portMapping,
            @Reference(target = "(openconfig.version=5.6.0)")
            OpenConfigDeviceConfiguration openConfigDeviceConfiguration,
            @Reference DeviceTransactionManager deviceTransactionManager,
            @Reference OCMetaDataTransaction ocMetaDataTransaction) {
        this.portMapping = portMapping;
        this.openConfigDeviceConfiguration = openConfigDeviceConfiguration;
        this.deviceTransactionManager = deviceTransactionManager;
        this.ocMetaDataTransaction = ocMetaDataTransaction;
    }

    @Override
    public String getOpenConfigVersion() {
        return VERSION;
    }

    @Override
    public Set<String> configurePortAdminState(String nodeId, String logicalConnPoint, Object adminStateType)
            throws OpenConfigInterfacesException {
        Mapping mapping = getMapping(nodeId, logicalConnPoint);
        Set<String> opticalChannels = mapping.getOpenconfigInfo() == null ? Set.of()
                : mapping.getOpenconfigInfo().getSupportedOpticalChannels();
        writeLogicalChannelsAdminState(nodeId, mapping.getSupportingPort(),
                Set.of(mapping.getSupportingCircuitPackName()), opticalChannels == null ? Set.of() : opticalChannels,
                toAdminState(adminStateType));
        return Set.of(mapping.getSupportingPort());
    }

    @Override
    public Set<String> disablePortAdminState(String nodeId, String supportingPort)
            throws OpenConfigInterfacesException {
        Map<String, Component> components = readComponents(nodeId);
        Set<String> transceivers = new HashSet<>();
        Set<String> opticalChannels = new HashSet<>();
        for (Component component : components.values()) {
            if (component.getState() != null && supportingPort.equals(component.getState().getParent())) {
                transceivers.add(component.getName());
            }
        }
        for (Component component : components.values()) {
            if (component.getState() != null && transceivers.contains(component.getState().getParent())) {
                opticalChannels.add(component.getName());
            }
        }
        writeLogicalChannelsAdminState(nodeId, supportingPort, transceivers, opticalChannels,
                AdminStateType.DISABLED);
        return Set.of(supportingPort);
    }

    @Override
    public String configureNetworkOpticalChannel(String nodeId, String logicalConnPoint, Object input)
            throws OpenConfigInterfacesException {
        if (!(input instanceof ServicePathInput servicePathInput)) {
            throw new OpenConfigInterfacesException("A service path input is required to configure the optical"
                    + " channel on node " + nodeId);
        }
        Mapping mapping = getMapping(nodeId, logicalConnPoint);
        Set<String> opticalChannels = mapping.getOpenconfigInfo() == null ? null
                : mapping.getOpenconfigInfo().getSupportedOpticalChannels();
        if (opticalChannels == null || opticalChannels.isEmpty()) {
            throw new OpenConfigInterfacesException("No optical channel is mapped to %s on node %s"
                    .formatted(logicalConnPoint, nodeId));
        }
        LOG.info("Configuring operational mode and central frequency for {} on node {}",
                mapping.getSupportingPort(), nodeId);
        var config = createOpticalChannelConfig(nodeId, servicePathInput);
        var augmentation = new Component1Builder()
                .setOpticalChannel(new OpticalChannelBuilder().setConfig(config).build()).build();
        StringBuilder names = new StringBuilder();
        for (String opticalChannel : opticalChannels) {
            openConfigDeviceConfiguration.configureComponent(nodeId,
                    new ComponentBuilder().setName(opticalChannel).addAugmentation(augmentation));
            names.append(opticalChannel).append(' ');
        }
        LOG.info("Successfully configured operational mode and central frequency for {} on node {}", names, nodeId);
        return names.toString();
    }

    @Override
    public Set<String> configureClientOpticalChannel(String nodeId, String logicalConnPoint,
            String componentProperty) throws OpenConfigInterfacesException {
        throw unsupported("Client optical channel configuration", nodeId);
    }

    @Override
    public Set<String> configureClientOpticalChannel(String nodeId, Set<String> opticalChannelIds,
            String componentProperty) throws OpenConfigInterfacesException {
        throw unsupported("Client optical channel configuration", nodeId);
    }

    @Override
    public String configureTransceiversTxLaser(String nodeId, String logicalConnPoint,
            List<Integer> channelIndexes, boolean isTxLaserEnabled) throws OpenConfigInterfacesException {
        // The requested indexes are OC200 conventions (1-based); 5.6.0 channels are discovered on the node
        return writeTxLaser(nodeId, getMapping(nodeId, logicalConnPoint).getSupportingCircuitPackName(),
                isTxLaserEnabled);
    }

    @Override
    public String disableTxLaser(String nodeId, String transceiver) throws OpenConfigInterfacesException {
        return writeTxLaser(nodeId, transceiver, false);
    }

    @Override
    public Set<String> configureInterface(String nodeId, String logicalConnPoint, boolean enableState)
            throws OpenConfigInterfacesException {
        throw unsupported("Client interface configuration", nodeId);
    }

    @Override
    public Set<String> configureInterface(String nodeId, Set<String> interfaceIds, boolean enableState)
            throws OpenConfigInterfacesException {
        throw unsupported("Client interface configuration", nodeId);
    }

    private String writeTxLaser(String nodeId, String transceiver, boolean enabled)
            throws OpenConfigInterfacesException {
        Component component = readComponents(nodeId).get(transceiver);
        var transceiverAug = component == null ? null
                : component.augmentation(org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver
                        .rev251211.Component1.class);
        if (transceiverAug == null || transceiverAug.getTransceiver() == null
                || transceiverAug.getTransceiver().getPhysicalChannels() == null) {
            throw new OpenConfigInterfacesException("No physical channel found for transceiver %s on node %s"
                    .formatted(transceiver, nodeId));
        }
        Map<ChannelKey, org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver.rev251211
                .physical.channel.top.physical.channels.Channel> channels = new LinkedHashMap<>();
        for (ChannelKey key : transceiverAug.getTransceiver().getPhysicalChannels().nonnullChannel().keySet()
                .stream().sorted(Comparator.comparing(ChannelKey::getIndex)).toList()) {
            var config = new org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver.rev251211
                    .physical.channel.top.physical.channels.channel.ConfigBuilder()
                    .setIndex(key.getIndex()).setTxLaser(enabled).build();
            var channel = new org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver.rev251211
                    .physical.channel.top.physical.channels.ChannelBuilder()
                    .setIndex(key.getIndex()).setConfig(config).build();
            channels.put(channel.key(), channel);
        }
        var laserAug = new org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.transceiver.rev251211
                .Component1Builder().setTransceiver(new TransceiverBuilder()
                        .setPhysicalChannels(new PhysicalChannelsBuilder().setChannel(channels).build()).build())
                .build();
        openConfigDeviceConfiguration.configureComponent(nodeId,
                new ComponentBuilder().setName(transceiver).addAugmentation(laserAug));
        LOG.info("Configured tx-laser {} on channels {} of transceiver {} on node {}", enabled, channels.keySet(),
                transceiver, nodeId);
        return transceiver;
    }

    private void writeLogicalChannelsAdminState(String nodeId, String port, Set<String> transceivers,
            Set<String> opticalChannels, AdminStateType adminState) throws OpenConfigInterfacesException {
        Set<Uint32> indexes = findLogicalChannels(nodeId, transceivers, opticalChannels);
        if (indexes.isEmpty()) {
            throw new OpenConfigInterfacesException("No logical channel is bound to port %s on node %s"
                    .formatted(port, nodeId));
        }
        for (Uint32 index : indexes) {
            var config = new org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114
                    .terminal.logical.channel.top.logical.channels.channel.ConfigBuilder()
                    .setIndex(index).setAdminState(adminState).build();
            openConfigDeviceConfiguration.configureLogicalChannel(nodeId,
                    new ChannelBuilder().setIndex(index).setConfig(config));
        }
        LOG.info("Updated admin state to {} on logical channels {} of port {} on node {}",
                adminState.getName(), indexes, port, nodeId);
    }

    private Set<Uint32> findLogicalChannels(String nodeId, Set<String> transceivers, Set<String> opticalChannels)
            throws OpenConfigInterfacesException {
        DataObjectIdentifier<TerminalDevice> iid = DataObjectIdentifier
                .builderOfInherited(OpenconfigTerminalDeviceData.class, TerminalDevice.class).build();
        var terminalDevice = deviceTransactionManager.getDataFromDevice(nodeId, LogicalDatastoreType.OPERATIONAL,
                iid, Timeouts.DEVICE_READ_TIMEOUT, Timeouts.DEVICE_READ_TIMEOUT_UNIT);
        if (terminalDevice.isEmpty() || terminalDevice.orElseThrow().getLogicalChannels() == null) {
            throw new OpenConfigInterfacesException("No logical channel found on node " + nodeId);
        }
        Set<Uint32> indexes = new TreeSet<>();
        for (Channel channel : terminalDevice.orElseThrow().getLogicalChannels().nonnullChannel().values()) {
            var ingress = channel.getIngress();
            if (ingress != null && ingress.getState() != null
                    && transceivers.contains(ingress.getState().getTransceiver())) {
                indexes.add(channel.key().getIndex());
            }
            if (channel.getLogicalChannelAssignments() == null) {
                continue;
            }
            for (var assignment : channel.getLogicalChannelAssignments().nonnullAssignment().values()) {
                if (assignment.getState() != null && assignment.getState().getOpticalChannel() != null
                        && opticalChannels.contains(assignment.getState().getOpticalChannel())) {
                    indexes.add(channel.key().getIndex());
                }
            }
        }
        return indexes;
    }

    private Map<String, Component> readComponents(String nodeId) throws OpenConfigInterfacesException {
        DataObjectIdentifier<Components> iid = DataObjectIdentifier
                .builderOfInherited(OpenconfigPlatformData.class, Components.class).build();
        var components = deviceTransactionManager.getDataFromDevice(nodeId, LogicalDatastoreType.OPERATIONAL, iid,
                Timeouts.DEVICE_READ_TIMEOUT, Timeouts.DEVICE_READ_TIMEOUT_UNIT);
        if (components.isEmpty() || components.orElseThrow().getComponent() == null) {
            throw new OpenConfigInterfacesException("No component found on node " + nodeId);
        }
        Map<String, Component> byName = new HashMap<>();
        components.orElseThrow().getComponent().values().forEach(c -> byName.put(c.getName(), c));
        return byName;
    }

    /** Converts a catalog operational mode id into the mode-id declared in the transceiver metadata. */
    private Uint16 resolveModeId(String nodeId, String catalogId) throws OpenConfigInterfacesException {
        var metaData = ocMetaDataTransaction.getXPDROpenTerminalMetaData();
        Set<Uint16> modeIds = new HashSet<>();
        if (metaData != null && metaData.getTransceiverInfo() != null
                && metaData.getTransceiverInfo().getTransceiver() != null) {
            for (var transceiver : metaData.getTransceiverInfo().getTransceiver().values()) {
                if (transceiver.getOperationalModes() == null
                        || transceiver.getOperationalModes().getOperationalMode() == null) {
                    continue;
                }
                for (var mode : transceiver.getOperationalModes().getOperationalMode().values()) {
                    if (catalogId.equals(mode.getCatalogId()) && mode.getModeId() != null) {
                        modeIds.add(mode.getModeId());
                    }
                }
            }
        }
        if (modeIds.size() != 1) {
            throw new OpenConfigInterfacesException(
                    "Operational mode %s has %d mode-id candidates in the metadata for node %s"
                            .formatted(catalogId, modeIds.size(), nodeId));
        }
        return modeIds.iterator().next();
    }

    private org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114
            .terminal.optical.channel.top.optical.channel.Config createOpticalChannelConfig(String nodeId,
                    ServicePathInput input) throws OpenConfigInterfacesException {
        ConfigBuilder config = new ConfigBuilder();
        boolean isAend = input.getAEndApiInfo() != null && nodeId.equals(input.getAEndApiInfo().getNodeId());
        String mode = isAend ? input.getAendOperationalMode() : input.getZendOperationalMode();
        if (mode != null) {
            config.setOperationalMode(resolveModeId(nodeId, mode));
        }
        if (input.getCenterFreq() != null) {
            config.setFrequency(FrequencyType.getDefaultInstance(
                    String.valueOf((long) (input.getCenterFreq().getValue().doubleValue() * 1_000_000))));
        }
        return config.build();
    }

    private static AdminStateType toAdminState(Object adminStateType) throws OpenConfigInterfacesException {
        if (adminStateType instanceof AdminStateType adminState) {
            return adminState;
        }
        if (adminStateType == null) {
            throw new OpenConfigInterfacesException("An admin state is required");
        }
        // The renderer passes an enum whose generated constant names (ENABLED, DISABLED, ...) match across versions
        String name = adminStateType.toString();
        AdminStateType adminState = AdminStateType.forName(name);
        if (adminState == null) {
            throw new OpenConfigInterfacesException("Unsupported admin state " + name);
        }
        return adminState;
    }

    private Mapping getMapping(String nodeId, String logicalConnPoint) throws OpenConfigInterfacesException {
        Mapping mapping = portMapping.getMapping(nodeId, logicalConnPoint);
        if (mapping == null) {
            throw new OpenConfigInterfacesException(("Port mapping was not found for node %s and logical connection"
                    + " point %s").formatted(nodeId, logicalConnPoint));
        }
        return mapping;
    }

    private static OpenConfigInterfacesException unsupported(String operation, String nodeId) {
        return new OpenConfigInterfacesException(
                "%s is not implemented for OpenConfig 5.6.0 on node %s".formatted(operation, nodeId));
    }
}
