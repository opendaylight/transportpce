/*
 * Copyright © 2024 NTT and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.renderer.openconfiginterface;

import java.util.List;
import java.util.Set;
import org.opendaylight.transportpce.common.mapping.MappingUtils;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigInterfacesException;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigProvisioning;
import org.opendaylight.yang.gen.v1.http.openconfig.net.yang.transport.types.rev230208.AdminStateType;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.device.renderer.rev260212.ServicePathInput;

/**
 * OpenConfigProvisioningFactory - façade for version-specific OpenConfig provisioning implementations.
 * Uses OSGI registry to discover and use registered version-specific services.
 * Resolves the version of each device through its port mapping.
 */
public class OpenConfigProvisioningFactory {

    private final OpenConfigProvisioningRegistry registry;
    private final MappingUtils mappingUtils;

    public OpenConfigProvisioningFactory(OpenConfigProvisioningRegistry registry, MappingUtils mappingUtils) {
        this.registry = registry;
        this.mappingUtils = mappingUtils;
    }

    private OpenConfigProvisioning getService(String nodeId) throws OpenConfigInterfacesException {
        String version = mappingUtils.getOpenConfigVersion(nodeId);
        if (version == null || version.isBlank()) {
            throw new OpenConfigInterfacesException("OpenConfig version not found for node: " + nodeId);
        }
        OpenConfigProvisioning service = registry.getService(version);
        if (service != null) {
            return service;
        }

        throw new OpenConfigInterfacesException(
                "OpenConfigProvisioning service not found for version: " + version + " on node: " + nodeId);
    }

    /**
     * Enable/disable admin-state of client/network port using the node's version.
     * OpenConfig 2.0.0 configures the port component directly, while OpenConfig 5.6.0 configures
     * the logical channels associated with the port.
     *
     * @param nodeId node to be provisioned
     * @param logicalConnPoint client or network logical connection point
     * @param adminStateType requested administrative state
     * @return set of configured port IDs
     * @throws OpenConfigInterfacesException if configuration fails
     */
    public Set<String> configurePortAdminState(String nodeId, String logicalConnPoint, AdminStateType adminStateType)
            throws OpenConfigInterfacesException {
        return getService(nodeId).configurePortAdminState(nodeId, logicalConnPoint, adminStateType);
    }

    /**
     * Disable the admin-state of the given port using the node's version.
     */
    public Set<String> disablePortAdminState(String nodeId, String supportingPort)
            throws OpenConfigInterfacesException {
        return getService(nodeId).disablePortAdminState(nodeId, supportingPort);
    }

    /**
     * Configure optical channel of network components using the node's version.
     */
    public String configureNetworkOpticalChannel(String nodeId, String logicalConnPoint, ServicePathInput input)
            throws OpenConfigInterfacesException {
        return getService(nodeId).configureNetworkOpticalChannel(nodeId, logicalConnPoint, input);
    }

    /**
     * Configure optical channel of client components using the node's version.
     */
    public Set<String> configureClientOpticalChannel(String nodeId, String logicalConnPoint, String componentProperty)
            throws OpenConfigInterfacesException {
        return getService(nodeId).configureClientOpticalChannel(nodeId, logicalConnPoint, componentProperty);
    }

    /**
     * Configure client optical channel for rollback using the node's version.
     */
    public Set<String> configureClientOpticalChannel(String nodeId, Set<String> opticalChannelIds,
                                                     String componentProperty) throws OpenConfigInterfacesException {
        return getService(nodeId).configureClientOpticalChannel(nodeId, opticalChannelIds, componentProperty);
    }

    /**
     * Configure interfaces of client components using the node's version.
     */
    public Set<String> configureClientInterface(String nodeId, String logicalConnPoint, boolean enableState)
            throws OpenConfigInterfacesException {
        return getService(nodeId).configureInterface(nodeId, logicalConnPoint, enableState);
    }

    /**
     * Configure client interfaces for rollback using the node's version.
     */
    public Set<String> configureClientInterface(String nodeId, Set<String> interfaceIds, boolean enableState)
            throws OpenConfigInterfacesException {
        return getService(nodeId).configureInterface(nodeId, interfaceIds, enableState);
    }

    /**
     * Configure transceiver tx-laser using the node's version.
     */
    public String configureTransceiversTxLaser(String nodeId, String logicalConnPoint,
                    List<Integer> channelIndexes, boolean isTxLaserEnabled)
            throws OpenConfigInterfacesException {
        return getService(nodeId).configureTransceiversTxLaser(nodeId, logicalConnPoint, channelIndexes,
                isTxLaserEnabled);
    }

    /**
     * Disable tx-laser using the node's version.
     */
    public String disableTxLaser(String nodeId, String transceiver) throws OpenConfigInterfacesException {
        return getService(nodeId).disableTxLaser(nodeId, transceiver);
    }
}
