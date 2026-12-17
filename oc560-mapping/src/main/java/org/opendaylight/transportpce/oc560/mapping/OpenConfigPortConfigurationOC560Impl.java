/*
 * Copyright © 2024 Orange and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.oc560.mapping;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import org.opendaylight.transportpce.common.catalog.CatalogUtils;
import org.opendaylight.transportpce.common.mapping.PortMapping;
import org.opendaylight.transportpce.common.network.NetworkTransactionService;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigDeviceConfiguration;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigInterfacesException;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigPortConfiguration;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.platform.rev250715.platform.component.top.components.ComponentBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.Component1Builder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.optical.channel.top.OpticalChannelBuilder;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.terminal.device.rev260114.terminal.optical.channel.top.optical.channel.ConfigBuilder;
import org.opendaylight.yangtools.yang.common.Decimal64;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OpenConfig 5.6.0 port configuration service. Target output power is written on the optical-channel components
 * and power limits come from the operational mode catalog. Admin state is carried by the logical channels (see
 * {@code OpenConfigProvisioningOC560}) and frequency by the optical channel configuration, so the
 * port-level operations are not supported here
 */
@Component(service = OpenConfigPortConfiguration.class,
           property = "version=5.6.0")
public class OpenConfigPortConfigurationOC560Impl implements OpenConfigPortConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(OpenConfigPortConfigurationOC560Impl.class);

    @Reference(target = "(openconfig.version=5.6.0)")
    private OpenConfigDeviceConfiguration openConfigDeviceConfiguration;

    @Reference(cardinality = ReferenceCardinality.OPTIONAL)
    private NetworkTransactionService networkTransactionService;

    @Override
    public String getOpenConfigVersion() {
        return "5.6.0";
    }

    @Override
    public void init(PortMapping portMappingService,
                     OpenConfigDeviceConfiguration openConfigDeviceConfigurationService) {
        this.openConfigDeviceConfiguration = openConfigDeviceConfigurationService;
    }

    @Override
    public String configurePortAdminState(String nodeId, String logicalConnPoint, boolean enable)
            throws OpenConfigInterfacesException {
        throw new OpenConfigInterfacesException("Port admin state is carried by logical channels for OpenConfig"
                + " 5.6.0 (node " + nodeId + ")");
    }

    @Override
    public void configureTargetOutputPower(String nodeId, Set<String> opticalChannels, BigDecimal power)
            throws OpenConfigInterfacesException {
        if (power == null || opticalChannels == null || opticalChannels.isEmpty()) {
            throw new OpenConfigInterfacesException("A power and at least one optical channel are required on node "
                    + nodeId);
        }
        for (String name : opticalChannels) {
            openConfigDeviceConfiguration.configureComponent(nodeId,
                    new ComponentBuilder().setName(name).addAugmentation(new Component1Builder()
                            .setOpticalChannel(
                                    new OpticalChannelBuilder().setConfig(
                                            new ConfigBuilder().setTargetOutputPower(Decimal64.valueOf(power)).build())
                                            .build())
                            .build()));
        }
        LOG.info("Configured target output power {} on {} for node {}", power, opticalChannels, nodeId);
    }

    @Override
    public void configurePortFrequency(String nodeId, String logicalConnPoint, long frequency)
            throws OpenConfigInterfacesException {
        throw new OpenConfigInterfacesException("Frequency is configured on the optical channel for OpenConfig"
                + " 5.6.0 (node " + nodeId + ")");
    }

    @Override
    public Map<String, Double> getPortPowerParameters(String operationalMode) {
        if (networkTransactionService == null) {
            LOG.warn("NetworkTransactionService not available, returning empty power parameters");
            return Map.of();
        }
        return new CatalogUtils(networkTransactionService).getMinMaxOutputPower(operationalMode);
    }
}
