/*
 * Copyright © 2017 AT&T, Inc. and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.opendaylight.transportpce.pce.service;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.ListeningExecutorService;
import com.google.common.util.concurrent.MoreExecutors;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import org.opendaylight.mdsal.binding.api.NotificationPublishService;
import org.opendaylight.transportpce.common.mapping.PortMapping;
import org.opendaylight.transportpce.common.network.NetworkTransactionService;
import org.opendaylight.transportpce.pce.PceComplianceCheck;
import org.opendaylight.transportpce.pce.PceComplianceCheckResult;
import org.opendaylight.transportpce.pce.PceSendingPceRPCs;
import org.opendaylight.transportpce.pce.gnpy.GnpyResult;
import org.opendaylight.transportpce.pce.gnpy.consumer.GnpyConsumer;
import org.opendaylight.transportpce.pce.orchestrator.PceCrossDomainPathAggregator;
import org.opendaylight.yang.gen.v1.gnpy.path.rev220615.result.Response;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.CancelResourceReserveInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.CancelResourceReserveOutput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.CancelResourceReserveOutputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRequestInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRequestInputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRequestOutput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRequestOutputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRerouteRequestInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRerouteRequestOutput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRerouteRequestOutputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.ServicePathRpcResult;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.ServicePathRpcResultBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.gnpy.GnpyResponse;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.gnpy.GnpyResponseBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.gnpy.gnpy.response.response.type.NoPathCaseBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.gnpy.gnpy.response.response.type.PathCaseBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.computation.request.input.ServiceAEndBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.computation.request.input.ServiceZEndBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.performance.PathPropertiesBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.performance.path.properties.PathMetric;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.performance.path.properties.PathMetricBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.service.path.rpc.result.PathDescription;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.service.path.rpc.result.PathDescriptionBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.ConnectionType;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.configuration.response.common.ConfigurationResponseCommonBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.AToZDirection;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.ZToADirection;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.RpcStatusEx;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.ServicePathNotificationTypes;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.response.parameters.sp.ResponseParametersBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.service.handler.header.ServiceHandlerHeaderBuilder;
import org.opendaylight.yangtools.binding.util.BindingMap;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component(immediate = true)
public class PathComputationServiceImpl implements PathComputationService {

    private static final Logger LOG = LoggerFactory.getLogger(PathComputationServiceImpl.class);
    private final NotificationPublishService notificationPublishService;
    private NetworkTransactionService networkTransactionService;
    private final ListeningExecutorService executor;
    private ServicePathRpcResult notification = null;
    private final GnpyConsumer gnpyConsumer;
    private PortMapping portMapping;
    private static String pceOperationalMode;
    private static ConnectionType connectionType;
    private int npathorder = 0;
    private static int kpathorder = 0;
    private static boolean is2ndStepHybrid = false;
    public static final String OR_PCE_OPER_MODE = "OpenROADM-PCE-Operation-Mode";
    public static final String TAPI_PCE_OPER_MODE = "T-API-PCE-Operation-Mode";

    @Activate
    public PathComputationServiceImpl(@Reference NetworkTransactionService networkTransactionService,
            @Reference NotificationPublishService notificationPublishService,
            @Reference GnpyConsumer gnpyConsumer,
            @Reference PortMapping portMapping) {
        this.notificationPublishService = notificationPublishService;
        this.networkTransactionService = networkTransactionService;
        this.executor = MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(5));
        this.gnpyConsumer = gnpyConsumer;
        this.portMapping = portMapping;
        this.setNpathOrder(0);
        LOG.info("PathComputationServiceImpl instantiated");
    }

    @SuppressFBWarnings(
        value = "UPM_UNCALLED_PRIVATE_METHOD",
        justification = "false positive, this method is used by public method cancelResourceReserve")
    private void sendNotifications(
            ServicePathNotificationTypes servicePathNotificationTypes,
            String serviceName,
            RpcStatusEx rpcStatusEx,
            String message,
            PathDescription pathDescription) {
        ServicePathRpcResultBuilder servicePathRpcResultBuilder =
            new ServicePathRpcResultBuilder()
                .setNotificationType(servicePathNotificationTypes)
                .setServiceName(serviceName)
                .setStatus(rpcStatusEx)
                .setStatusMessage(message);
        if (pathDescription != null) {
            servicePathRpcResultBuilder.setPathDescription(pathDescription);
        }
        this.notification = servicePathRpcResultBuilder.build();
        try {
            notificationPublishService.putNotification(this.notification);
            LOG.info("PCSI: send notification ServicePathRpcResult of ServicePathNotifType = {} with "
                + "2ndStehybrid: {} and RPcStatusEx = {}", servicePathNotificationTypes, is2ndStepHybrid, rpcStatusEx);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.info("notification offer rejected: ", e);
        }
    }

    private void evaluatePceOperType(String serviceName) throws IllegalArgumentException {
        //check whether service name corresponds to an Uuid or not
        PathComputationServiceImpl.setPceOperationalMode(PathComputationServiceImpl.OR_PCE_OPER_MODE);
        if (serviceName == null) {
            LOG.info("serviceName null, PCE operational mode set as OpenROADM by default");
            return;
        }
        Pattern uuidRegex =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
        if (uuidRegex.matcher(serviceName).matches()) {
            PathComputationServiceImpl.setPceOperationalMode(PathComputationServiceImpl.TAPI_PCE_OPER_MODE);
            LOG.info("serviceName {} identified as an UUID, PCE operational mode set as TAPI", serviceName);
        }
    }

    @Override
    public ListenableFuture<CancelResourceReserveOutput> cancelResourceReserve(CancelResourceReserveInput input) {
        LOG.info("cancelResourceReserve");
        evaluatePceOperType(input.getServiceName());
        return executor.submit(new Callable<CancelResourceReserveOutput>() {

            @Override
            public CancelResourceReserveOutput call() throws Exception {
                sendNotifications(
                        ServicePathNotificationTypes.CancelResourceReserve,
                        input.getServiceName(),
                        RpcStatusEx.Pending,
                        "Service compliant, submitting cancelResourceReserve Request ...",
                        null);
                PceSendingPceRPCs sendingPCE = new PceSendingPceRPCs(gnpyConsumer, getPceOperationalMode());
                sendingPCE.cancelResourceReserve();
                LOG.info("in PathComputationServiceImpl : {}",
                        Boolean.TRUE.equals(sendingPCE.getSuccess())
                            ? "ResourceReserve cancelled !"
                            : "Cancelling ResourceReserve failed !");
                sendNotifications(
                        ServicePathNotificationTypes.CancelResourceReserve,
                        input.getServiceName(),
                        RpcStatusEx.Successful,
                        "cancel Resource Reserve successful!",
                        null);
                return new CancelResourceReserveOutputBuilder()
                    .setConfigurationResponseCommon(
                        new ConfigurationResponseCommonBuilder()
                            .setAckFinalIndicator("Yes")
                            .setRequestId(input.getServiceHandlerHeader().getRequestId())
                            .setResponseCode("200")
                            .setResponseMessage("")
                            .build())
                    .build();
            }
        });
    }

    @Override
    public ListenableFuture<PathComputationRequestOutput> pathComputationRequest(PathComputationRequestInput input) {
        LOG.debug("input parameters are : input = {}", input.toString());
        evaluatePceOperType(input.getServiceName());
        return executor.submit(new Callable<PathComputationRequestOutput>() {

            @Override
            public PathComputationRequestOutput call() throws Exception {
                PathComputationRequestOutputBuilder output = new PathComputationRequestOutputBuilder();
                ConfigurationResponseCommonBuilder configurationResponseCommon =
                        new ConfigurationResponseCommonBuilder();
                PceComplianceCheckResult check = PceComplianceCheck.check(input);
                if (!check.hasPassed()) {
                    LOG.error("Path not calculated, service not compliant : {}", check.getMessage());
                    String errMessage = "Path not calculated, service not compliant : %s".formatted(check.getMessage());
                    sendNotifications(ServicePathNotificationTypes.PathComputationRequest,
                        input.getServiceName(),
                        RpcStatusEx.Failed,
                        errMessage,
                        null);
                    configurationResponseCommon
                            .setAckFinalIndicator("Yes")
                            .setRequestId(input.getServiceHandlerHeader().getRequestId())
                            .setResponseCode("Path not calculated")
                            .setResponseMessage(errMessage);
                    return output
                        .setConfigurationResponseCommon(configurationResponseCommon.build())
                        .setResponseParameters(null)
                        .build();
                }
                sendNotifications(ServicePathNotificationTypes.PathComputationRequest,
                    input.getServiceName(),
                    RpcStatusEx.Pending,
                    "Service compliant, submitting pathComputation Request ...",
                    null);
                PceCrossDomainPathAggregator pcdpa = PceCrossDomainPathAggregator.getInstance();
                PceSendingPceRPCs sendingPCE =
                    new PceSendingPceRPCs(input, networkTransactionService, gnpyConsumer, portMapping,
                            getPceOperationalMode(), pcdpa.getIsSecondStepHybrid(), pcdpa.getIsFirstStepHybrid(),
                            npathorder, kpathorder);
                pcdpa.setSecondStepPCtoAborted(false);
                sendingPCE.pathComputation();
                String message = sendingPCE.getMessage();
                String responseCode = sendingPCE.getResponseCode();
                LOG.info("PCE response: {} {}", message, responseCode);

                //add the GNPy result
                GnpyResult gnpyAtoZ = sendingPCE.getGnpyAtoZ();
                GnpyResult gnpyZtoA = sendingPCE.getGnpyZtoA();
                List<GnpyResponse> listResponse = new ArrayList<>();
                if (gnpyAtoZ != null) {
                    GnpyResponse respAtoZ = generateGnpyResponse(gnpyAtoZ.getResponse(),"A-to-Z");
                    listResponse.add(respAtoZ);
                }
                if (gnpyZtoA != null) {
                    GnpyResponse respZtoA = generateGnpyResponse(gnpyZtoA.getResponse(),"Z-to-A");
                    listResponse.add(respZtoA);
                }
                output
                    .setGnpyResponse(
                        listResponse.stream()
                            .collect(BindingMap.toMap()));

                PathDescriptionBuilder path = sendingPCE.getPathDescription();
                if (Boolean.FALSE.equals(sendingPCE.getSuccess()) || (path == null)) {
                    if (pcdpa.getIsSecondStepHybrid()) {
                        pcdpa.setSecondStepPCtoAborted(false);
                    }
                    if (!is2ndStepHybrid) {
                        sendNotifications(ServicePathNotificationTypes.PathComputationRequest,
                            input.getServiceName(),
                            RpcStatusEx.Failed,
                            message,
                            null);
                    }
                    return output
                        .setConfigurationResponseCommon(
                            configurationResponseCommon
                                .setAckFinalIndicator("Yes")
                                .setRequestId(input.getServiceHandlerHeader().getRequestId())
                                .setResponseCode(responseCode)
                                .setResponseMessage(message)
                                .build())
                        .build();
                }
                // Path calculator returned Success
                LOG.info("PCSI999  ...Cross-Domain Service container = {}", path.getCrossDomainService());
                PathDescription pathDescription =
                    new PathDescriptionBuilder()
                        .setAToZDirection(path.getAToZDirection())
                        .setZToADirection(path.getZToADirection())
                        .setCrossDomainService(path.getCrossDomainService())
                        .build();
                if (!is2ndStepHybrid) {
                    sendNotifications(ServicePathNotificationTypes.PathComputationRequest,
                        input.getServiceName(),
                        RpcStatusEx.Successful,
                        message,
                        pathDescription);
                }

                org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910
                        .response.parameters.sp.response.parameters.PathDescription pathDescription1 =
                    new org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910
                            .response.parameters.sp.response.parameters.PathDescriptionBuilder()
                        .setAToZDirection(path.getAToZDirection())
                        .setZToADirection(path.getZToADirection())
                        .build();
                output
                    .setConfigurationResponseCommon(
                        configurationResponseCommon
                            .setAckFinalIndicator("Yes")
                            .setRequestId(input.getServiceHandlerHeader().getRequestId())
                            .setResponseCode(responseCode)
                            .setResponseMessage(message)
                            .build())
                    .setResponseParameters(
                        new ResponseParametersBuilder().setPathDescription(pathDescription1).build());
                //debug prints
                AToZDirection atoz = pathDescription.getAToZDirection();
                if ((atoz != null) && (atoz.getAToZ() != null)) {
                    LOG.debug("Impl AtoZ Notification: [{}] elements in description", atoz.getAToZ().size());
                    for (org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422
                            .path.description.atoz.direction.AToZKey key : atoz.getAToZ().keySet()) {
                        LOG.debug("Impl AtoZ Notification: [{}] {}", key, atoz.getAToZ().get(key));
                    }
                }
                ZToADirection ztoa = pathDescription.getZToADirection();
                if ((ztoa != null) && (ztoa.getZToA() != null)) {
                    LOG.debug("Impl ZtoA Notification: [{}] elements in description", ztoa.getZToA().size());
                    for (org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422
                            .path.description.ztoa.direction.ZToAKey key : ztoa.getZToA().keySet()) {
                        LOG.debug("Impl ZtoA Notification: [{}] {}", key, ztoa.getZToA().get(key));
                    }
                }
                return output.build();
            }
        });
    }

    @Override
    public ListenableFuture<PathComputationRerouteRequestOutput> pathComputationRerouteRequest(
            PathComputationRerouteRequestInput input) {
        evaluatePceOperType("NotAUuid");
        return executor.submit(() -> {
            PathComputationRerouteRequestOutputBuilder output = new PathComputationRerouteRequestOutputBuilder();
            ConfigurationResponseCommonBuilder configurationResponseCommon = new ConfigurationResponseCommonBuilder()
                    .setRequestId("none");
            PceComplianceCheckResult check = PceComplianceCheck.check(input);
            if (!check.hasPassed()) {
                LOG.error("Path not calculated, path computation reroute request not compliant : {}",
                        check.getMessage());
                configurationResponseCommon
                        .setAckFinalIndicator("Yes")
                        .setResponseCode("Path not calculated")
                        .setResponseMessage(check.getMessage());
                return output
                        .setConfigurationResponseCommon(configurationResponseCommon.build())
                        .build();
            }
            PathComputationRequestInput pathComputationInput = new PathComputationRequestInputBuilder()
                    .setServiceName("no_name")
                    .setServiceHandlerHeader(new ServiceHandlerHeaderBuilder().setRequestId("none").build())
                    .setServiceAEnd(new ServiceAEndBuilder(input.getServiceAEnd()).build())
                    .setServiceZEnd(new ServiceZEndBuilder(input.getServiceZEnd()).build())
                    .setHardConstraints(input.getHardConstraints())
                    .setPceRoutingMetric(input.getPceRoutingMetric())
                    .setResourceReserve(false)
                    .setSoftConstraints(input.getSoftConstraints())
                    .setRoutingMetric(input.getRoutingMetric())
                    .build();
            PceCrossDomainPathAggregator pcdpa = PceCrossDomainPathAggregator.getInstance();
            PceSendingPceRPCs sendingPCE = new PceSendingPceRPCs(pathComputationInput, networkTransactionService,
                    gnpyConsumer, portMapping, input.getEndpoints(), getPceOperationalMode(),
                    pcdpa.getIsSecondStepHybrid(), pcdpa.getIsFirstStepHybrid(), npathorder, kpathorder);
            sendingPCE.pathComputation();
            String message = sendingPCE.getMessage();
            String responseCode = sendingPCE.getResponseCode();
            LOG.info("PCE response: {} {}", message, responseCode);
            return output.setConfigurationResponseCommon(
                    configurationResponseCommon
                            .setAckFinalIndicator("Yes")
                            .setResponseCode(responseCode)
                            .setResponseMessage(message)
                            .build())
                    .build();
        });
    }

    public GnpyResponse generateGnpyResponse(Response responseGnpy, String pathDir) {
        if (responseGnpy == null) {
            return new GnpyResponseBuilder()
                .setPathDir(pathDir)
                .setResponseType(null)
                .setFeasibility(true)
                .build();
        }
        if (responseGnpy.getResponseType()
                instanceof org.opendaylight.yang.gen.v1.gnpy.path.rev220615.result.response.response.type.NoPathCase) {
            LOG.info("GNPy : path is not feasible");
            org.opendaylight.yang.gen.v1.gnpy.path.rev220615.result.response.response.type.NoPathCase
                    noPathGnpy =
                (org.opendaylight.yang.gen.v1.gnpy.path.rev220615.result.response.response.type.NoPathCase)
                    responseGnpy.getResponseType();
            return new GnpyResponseBuilder()
                .setPathDir(pathDir)
                .setResponseType(
                    new NoPathCaseBuilder()
                        .setNoPath(noPathGnpy.getNoPath())
                        .build())
                .setFeasibility(false)
                .build();
        }
        if (responseGnpy.getResponseType()
                instanceof org.opendaylight.yang.gen.v1.gnpy.path.rev220615.result.response.response.type.PathCase) {
            LOG.info("GNPy : path is feasible");
            org.opendaylight.yang.gen.v1.gnpy.path.rev220615.result.response.response.type.PathCase
                    pathCase =
                (org.opendaylight.yang.gen.v1.gnpy.path.rev220615.result.response.response.type.PathCase)
                    responseGnpy.getResponseType();
            List<org.opendaylight.yang.gen.v1.gnpy.path.rev220615.generic.path.properties.path.properties.PathMetric>
                    pathMetricList =
                new ArrayList<>(pathCase.getPathProperties().getPathMetric().values());
            List<PathMetric> gnpyPathMetricList = new ArrayList<>();
            for (org.opendaylight.yang.gen.v1.gnpy.path.rev220615.generic.path.properties.path.properties.PathMetric
                    pathMetricGnpy : pathMetricList) {
                gnpyPathMetricList.add(
                    new PathMetricBuilder()
                        .setMetricType(pathMetricGnpy.getMetricType())
                        .setAccumulativeValue(pathMetricGnpy.getAccumulativeValue())
                        .build());
            }
            return new GnpyResponseBuilder()
                .setPathDir(pathDir)
                .setResponseType(
                    new PathCaseBuilder()
                        .setPathProperties(
                            new PathPropertiesBuilder()
                                .setPathMetric(gnpyPathMetricList.stream().collect(BindingMap.toMap()))
                                .build())
                        .build())
                .setFeasibility(true)
                .build();
        }
        return new GnpyResponseBuilder()
            .setPathDir(pathDir)
            .setResponseType(null)
            .setFeasibility(true)
            .build();
    }

    public static String getPceOperationalMode() {
        return pceOperationalMode;
    }

    public static void setPceOperationalMode(String pceOperMode) {
        PathComputationServiceImpl.pceOperationalMode = pceOperMode;
    }

    @Override
    public void setNpathOrder(Integer npathOrder) {
        this.npathorder = npathOrder;
    }

    public static void setKpathOrder(Integer kpathOrder) {
        PathComputationServiceImpl.kpathorder = kpathOrder;
    }

    public static void setIsSecondStepHybrid(boolean secondStepHybrid) {
        PathComputationServiceImpl.is2ndStepHybrid = secondStepHybrid;
    }

    public static void setConnectionType(ConnectionType connType) {
        PathComputationServiceImpl.connectionType = connType;
    }

    public static ConnectionType getConnectionType() {
        return PathComputationServiceImpl.connectionType;
    }


}
