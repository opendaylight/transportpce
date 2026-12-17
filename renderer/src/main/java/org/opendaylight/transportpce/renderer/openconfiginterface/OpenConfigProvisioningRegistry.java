/*
 * Copyright © 2026 Orange and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.renderer.openconfiginterface;

import java.util.concurrent.CopyOnWriteArrayList;
import org.opendaylight.transportpce.common.mapping.PortMappingRegistry;
import org.opendaylight.transportpce.common.openconfiginterfaces.OpenConfigProvisioning;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * OpenConfigProvisioningRegistry - OSGI registry for discovering OpenConfigProvisioning services.
 * Manages version-specific implementations (OC2.0.0, OC5.6.0) registered in separate bundles.
 * Uses dynamic service discovery with MULTIPLE cardinality and DYNAMIC policy to support
 * hot-plugging of version implementations.
 */
@Component(service = OpenConfigProvisioningRegistry.class, immediate = true)
public class OpenConfigProvisioningRegistry {

    private static final Logger LOG = LoggerFactory.getLogger(OpenConfigProvisioningRegistry.class);

    private final CopyOnWriteArrayList<OpenConfigProvisioning> provisioningServices =
            new CopyOnWriteArrayList<>();

    @Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC)
    public void bindOpenConfigProvisioningService(OpenConfigProvisioning service) {
        String version = service.getOpenConfigVersion();
        LOG.info("Binding OpenConfigProvisioning service for OpenConfig version {}", version);
        provisioningServices.add(service);
    }

    public void unbindOpenConfigProvisioningService(OpenConfigProvisioning service) {
        String version = service.getOpenConfigVersion();
        LOG.info("Unbinding OpenConfigProvisioning service for OpenConfig version {}", version);
        provisioningServices.remove(service);
    }

    /**
     * Get OpenConfigProvisioning service for specified OpenConfig version.
     *
     * @param version OpenConfig version (e.g., "2.0.0", "5.6.0")
     *
     * @return OpenConfigProvisioning implementation for the version, or null if not found
     */
    public OpenConfigProvisioning getService(String version) {
        String serviceVersion = PortMappingRegistry.normalizeVersion(version);
        for (OpenConfigProvisioning service : provisioningServices) {
            if (service.getOpenConfigVersion().equals(serviceVersion)) {
                LOG.debug("Found OpenConfigProvisioning service for version {}", version);
                return service;
            }
        }
        LOG.warn("No OpenConfigProvisioning service found for version {}", version);
        return null;
    }

    /**
     * Get all registered OpenConfigProvisioning services.
     *
     * @return list of all registered services
     */
    public CopyOnWriteArrayList<OpenConfigProvisioning> getAllServices() {
        return new CopyOnWriteArrayList<>(provisioningServices);
    }
}
