/*
 * Copyright © 2026 Orange and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.oc560.mapping;

import org.opendaylight.transportpce.common.device.DeviceTransactionManager;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceConfiguration;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceConfigurationVersionService;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceWriter;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigInterfacesException;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev241205.OpenconfigInterfacesData;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev241205.interfaces.top.Interfaces;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev241205.interfaces.top.interfaces.Interface;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev241205.interfaces.top.interfaces.InterfaceBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev241205.interfaces.top.interfaces.InterfaceKey;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.OpenconfigPlatformData;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.Components;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.components.Component;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.components.ComponentBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.components.ComponentKey;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.OpenconfigTerminalDeviceData;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.device.top.TerminalDevice;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.logical.channel.top.LogicalChannels;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.logical.channel.top.logical.channels.Channel;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.logical.channel.top.logical.channels.ChannelBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.logical.channel.top.logical.channels.ChannelKey;
import org.opendaylight.yangtools.binding.DataObjectIdentifier;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Reference;

@org.osgi.service.component.annotations.Component(
        service = {OpenConfigDeviceConfiguration.class, OpenConfigDeviceConfigurationVersionService.class},
        property = "openconfig.version=5.6.0")
public final class OpenConfigDeviceConfigurationOC560 implements OpenConfigDeviceConfigurationVersionService {
    private final OpenConfigDeviceWriter writer;

    @Activate
    public OpenConfigDeviceConfigurationOC560(@Reference DeviceTransactionManager deviceTransactionManager) {
        writer = new OpenConfigDeviceWriter(deviceTransactionManager);
    }

    @Override
    public String getVersion() {
        return "openconfig-560";
    }

    @Override
    public <T> void configureComponent(String nodeId, T builder) throws OpenConfigInterfacesException {
        if (!(builder instanceof ComponentBuilder componentBuilder)) {
            throw new OpenConfigInterfacesException("Expected an OpenConfig 5.6 component builder");
        }
        if (componentBuilder.getName() == null || componentBuilder.getName().isBlank()) {
            throw new OpenConfigInterfacesException("OpenConfig 5.6 component name is required for node " + nodeId);
        }
        var identifier = DataObjectIdentifier.builderOfInherited(OpenconfigPlatformData.class, Components.class)
                .child(Component.class, new ComponentKey(componentBuilder.getName())).build();
        writer.write(nodeId, identifier, componentBuilder.build());
    }

    @Override
    public <T> void configureInterface(String nodeId, T builder) throws OpenConfigInterfacesException {
        if (!(builder instanceof InterfaceBuilder interfaceBuilder)) {
            throw new OpenConfigInterfacesException("Expected an OpenConfig 5.6 interface builder");
        }
        var interfaceKey = interfaceBuilder.key();
        var interfaceName = interfaceKey == null ? interfaceBuilder.getName() : interfaceKey.getName();
        if (interfaceName == null || interfaceName.isBlank()) {
            throw new OpenConfigInterfacesException("OpenConfig 5.6 interface name is required for node " + nodeId);
        }
        var identifier = DataObjectIdentifier.builderOfInherited(OpenconfigInterfacesData.class, Interfaces.class)
                .child(Interface.class, new InterfaceKey(interfaceName)).build();
        writer.write(nodeId, identifier, interfaceBuilder.build());
    }

    @Override
    public <T> void configureLogicalChannel(String nodeId, T builder) throws OpenConfigInterfacesException {
        if (!(builder instanceof ChannelBuilder channelBuilder)) {
            throw new OpenConfigInterfacesException("Expected an OpenConfig 5.6 logical channel builder");
        }
        if (channelBuilder.getIndex() == null) {
            throw new OpenConfigInterfacesException(
                    "OpenConfig 5.6 logical channel index is required for node " + nodeId);
        }
        var identifier = DataObjectIdentifier.builderOfInherited(OpenconfigTerminalDeviceData.class,
                        TerminalDevice.class)
                .child(LogicalChannels.class)
                .child(Channel.class, new ChannelKey(channelBuilder.getIndex()))
                .build();
        writer.write(nodeId, identifier, channelBuilder.build());
    }
}
