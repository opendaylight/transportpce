/*
 * Copyright © 2026 Orange and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.opendaylight.transportpce.oc200.mapping;

import org.opendaylight.transportpce.common.device.DeviceTransactionManager;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceConfiguration;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceConfigurationVersionService;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceWriter;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigInterfacesException;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev221025.OpenconfigInterfacesData;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev221025.interfaces.top.Interfaces;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev221025.interfaces.top.interfaces.Interface;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev221025.interfaces.top.interfaces.InterfaceBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.interfaces.rev221025.interfaces.top.interfaces.InterfaceKey;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev221220.OpenconfigPlatformData;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev221220.platform.component.top.Components;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev221220.platform.component.top.components.Component;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev221220.platform.component.top.components.ComponentBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev221220.platform.component.top.components.ComponentKey;
import org.opendaylight.yangtools.binding.DataObjectIdentifier;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Reference;

@org.osgi.service.component.annotations.Component(
        service = {OpenConfigDeviceConfiguration.class, OpenConfigDeviceConfigurationVersionService.class},
        property = "openconfig.version=2.0.0")
public final class OpenConfigDeviceConfigurationOC200 implements OpenConfigDeviceConfigurationVersionService {
    private final OpenConfigDeviceWriter writer;

    @Activate
    public OpenConfigDeviceConfigurationOC200(@Reference DeviceTransactionManager deviceTransactionManager) {
        this.writer = new OpenConfigDeviceWriter(deviceTransactionManager);
    }

    @Override
    public String getVersion() {
        return "openconfig-200";
    }

    @Override
    public <T> void configureComponent(String nodeId, T builder) throws OpenConfigInterfacesException {
        if (!(builder instanceof ComponentBuilder componentBuilder)) {
            throw new OpenConfigInterfacesException("Expected an OpenConfig 2.0 component builder");
        }
        var identifier = DataObjectIdentifier.builderOfInherited(OpenconfigPlatformData.class, Components.class)
                .child(Component.class, new ComponentKey(componentBuilder.getName())).build();
        writer.write(nodeId, identifier, componentBuilder.build());
    }

    @Override
    public <T> void configureInterface(String nodeId, T builder) throws OpenConfigInterfacesException {
        if (!(builder instanceof InterfaceBuilder interfaceBuilder)) {
            throw new OpenConfigInterfacesException("Expected an OpenConfig 2.0 interface builder");
        }
        var identifier = DataObjectIdentifier.builderOfInherited(OpenconfigInterfacesData.class, Interfaces.class)
                .child(Interface.class, new InterfaceKey(interfaceBuilder.getName())).build();
        writer.write(nodeId, identifier, interfaceBuilder.build());
    }
}
