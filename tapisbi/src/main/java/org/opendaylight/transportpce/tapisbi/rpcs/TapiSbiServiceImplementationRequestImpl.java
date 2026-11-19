/*
 * Copyright © 2026 Orange, Inc. and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.opendaylight.transportpce.tapisbi.rpcs;

import com.google.common.util.concurrent.ListenableFuture;
import java.util.concurrent.ExecutionException;
import org.opendaylight.transportpce.tapisbi.renderer.TapiSbiRendererOperations;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.tapisbi.rev260410.TapiSbiServiceImplementationRequest;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.tapisbi.rev260410.TapiSbiServiceImplementationRequestInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.tapisbi.rev260410.TapiSbiServiceImplementationRequestOutput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.tapisbi.rev260410.TapiSbiServiceImplementationRequestOutputBuilder;
import org.opendaylight.yangtools.yang.common.RpcResult;
import org.opendaylight.yangtools.yang.common.RpcResultBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public class TapiSbiServiceImplementationRequestImpl implements TapiSbiServiceImplementationRequest {
    private static final Logger LOG = LoggerFactory.getLogger(TapiSbiServiceImplementationRequestImpl.class);
    private final TapiSbiRendererOperations tapiSbiRendererOperation;

    public TapiSbiServiceImplementationRequestImpl(TapiSbiRendererOperations sbiRendererOperation) {
        this.tapiSbiRendererOperation = sbiRendererOperation;

    }

    @Override
    public ListenableFuture<RpcResult<TapiSbiServiceImplementationRequestOutput>> invoke(
            TapiSbiServiceImplementationRequestInput input) {
        String serviceName = input.getServiceName();
        LOG.info("Calling RPC service impl request {}", serviceName);
        // TODO: provide implementation of this RPC
        LOG.debug("TapiSbiServiceImplementationRequest invoked leveraging {}", tapiSbiRendererOperation.getClass());
        TapiSbiServiceImplementationRequestOutput output = null;
        try {
            output = this.tapiSbiRendererOperation.serviceImplementation(input, false).get();
        } catch (InterruptedException | ExecutionException e) {
            LOG.error("RPC service implementation failed !", e);
            Thread.currentThread().interrupt();
        }


        return RpcResultBuilder.success(new TapiSbiServiceImplementationRequestOutputBuilder(output).build())
            .buildFuture();
    }
}
