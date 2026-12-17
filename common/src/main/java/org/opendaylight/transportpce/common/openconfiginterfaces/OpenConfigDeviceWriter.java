/*
 * Copyright © 2026 Orange and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.common.openconfiginterfaces;

import java.util.concurrent.ExecutionException;
import org.opendaylight.mdsal.common.api.LogicalDatastoreType;
import org.opendaylight.transportpce.common.Timeouts;
import org.opendaylight.transportpce.common.device.DeviceTransaction;
import org.opendaylight.transportpce.common.device.DeviceTransactionManager;
import org.opendaylight.yangtools.binding.DataObject;
import org.opendaylight.yangtools.binding.DataObjectIdentifier;

/**
 * Writes version-specific OpenConfig data to a mounted device.
 */
public final class OpenConfigDeviceWriter {
    private final DeviceTransactionManager deviceTransactionManager;

    public OpenConfigDeviceWriter(DeviceTransactionManager deviceTransactionManager) {
        this.deviceTransactionManager = deviceTransactionManager;
    }

    @SuppressWarnings("checkstyle:IllegalCatch")
    public <T extends DataObject> void write(String nodeId, DataObjectIdentifier<T> identifier, T data)
            throws OpenConfigInterfacesException {
        DeviceTransaction transaction;
        try {
            transaction = deviceTransactionManager.getDeviceTransaction(nodeId).get()
                    .orElseThrow(() -> new OpenConfigInterfacesException(
                            "Device transaction was not found for node %s".formatted(nodeId)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OpenConfigInterfacesException(
                    "Interrupted obtaining transaction for node %s".formatted(nodeId), e);
        } catch (ExecutionException e) {
            throw new OpenConfigInterfacesException("Failed to obtain transaction for node %s".formatted(nodeId), e);
        }
        try {
            transaction.merge(LogicalDatastoreType.CONFIGURATION, identifier, data);
        } catch (RuntimeException e) {
            transaction.cancel();
            throw new OpenConfigInterfacesException("Failed to prepare configuration for node %s".formatted(nodeId), e);
        }
        try {
            transaction.commit(Timeouts.DEVICE_WRITE_TIMEOUT, Timeouts.DEVICE_WRITE_TIMEOUT_UNIT).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OpenConfigInterfacesException("Interrupted configuring node %s".formatted(nodeId), e);
        } catch (ExecutionException e) {
            throw new OpenConfigInterfacesException("Failed to configure node %s".formatted(nodeId), e);
        }
    }
}
