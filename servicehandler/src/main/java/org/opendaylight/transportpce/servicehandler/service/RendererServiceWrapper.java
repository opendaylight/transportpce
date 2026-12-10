/*
 * Copyright © 2017 Orange, Inc. and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.opendaylight.transportpce.servicehandler.service;

import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.ListeningExecutorService;
import com.google.common.util.concurrent.MoreExecutors;
import java.util.concurrent.Executors;
import org.opendaylight.mdsal.binding.api.NotificationPublishService;
import org.opendaylight.transportpce.common.ResponseCodes;
import org.opendaylight.transportpce.renderer.provisiondevice.RendererServiceOperations;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.renderer.rev210915.ServiceDeleteInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.renderer.rev210915.ServiceDeleteInputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.renderer.rev210915.ServiceDeleteOutput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.renderer.rev210915.ServiceDeleteOutputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.servicehandler.rev261210.ServiceRpcResultSh;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.servicehandler.rev261210.ServiceRpcResultSh.NotificationType;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.servicehandler.rev261210.ServiceRpcResultShBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.ServiceNotificationTypes;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.configuration.response.common.ConfigurationResponseCommon;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.configuration.response.common.ConfigurationResponseCommonBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.service.ServiceAEndBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.service.ServiceZEndBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.TempServiceDeleteInput;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.service.list.Services;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.service.list.ServicesBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.RpcStatusEx;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.service.handler.header.ServiceHandlerHeader;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.service.handler.header.ServiceHandlerHeaderBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Class to call RendererServiceOperations.
 *
 * @author Martial Coulibaly ( martial.coulibaly@gfi.com ) on behalf of Orange
 *
 */
public class RendererServiceWrapper {

    private static final Logger LOG = LoggerFactory.getLogger(RendererServiceWrapper.class);
    private final RendererServiceOperations rendererServiceOperations;
    private final NotificationPublishService notificationPublishService;
    private ServiceRpcResultSh notification = null;
    private final ListeningExecutorService executor;

    public RendererServiceWrapper(RendererServiceOperations rendererServiceOperations,
            NotificationPublishService notificationPublishService) {
        this.rendererServiceOperations = rendererServiceOperations;
        this.notificationPublishService = notificationPublishService;
        this.executor = MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(5));
    }

    private void sendNotifications(ServiceRpcResultSh notif) {
        try {
            notificationPublishService.putNotification(notif);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.info("notification offer rejected : ", e);
        }
    }

    public ServiceDeleteOutput performRenderer(ServiceDeleteInput serviceDeleteInput,
            ServiceNotificationTypes notifType, Services service) {
        if (validateParams(serviceDeleteInput.getServiceName(), serviceDeleteInput.getServiceHandlerHeader(), false)) {
            return performRenderer(serviceDeleteInput.getServiceName(), serviceDeleteInput.getServiceHandlerHeader(),
                    ServiceNotificationTypes.ServiceDeleteResult, service);
        } else {
            return returnRendererFailed();
        }
    }


    // TODO: Here is where the  we are sending null values for the service and that is causing issues
    // We are performing renderer using null values
    public ServiceDeleteOutput performRenderer(
            TempServiceDeleteInput tempServiceDeleteInput,
            ServiceNotificationTypes notifType,
            org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530
                    .temp.service.list.Services tempService) {
        String commonId = tempServiceDeleteInput.getCommonId();
        return validateParams(commonId, null, true)
            ? performRenderer(tempServiceDeleteInput,
                new ServiceHandlerHeaderBuilder().setRequestId(commonId).build(),
                ServiceNotificationTypes.ServiceDeleteResult,
                tempService)
            : returnRendererFailed();
    }

    private ServiceDeleteOutput performRenderer(
            TempServiceDeleteInput tempServiceDeleteInput,
            ServiceHandlerHeader serviceHandlerHeader,
            ServiceNotificationTypes notifType,
            org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530
                    .temp.service.list.Services tempService) {
        String commonId = tempServiceDeleteInput.getCommonId();
        notification = new ServiceRpcResultShBuilder()
                .setNotificationType(new NotificationType(notifType))
                .setServiceName(commonId)
                .setStatus(RpcStatusEx.Pending)
                .setStatusMessage("Service compliant, submitting temp service delete Request ...")
                .build();
        sendNotifications(notification);
        FutureCallback<ServiceDeleteOutput> rendererCallback =
                new ServiceDeleteOutputFutureCallback(notifType, commonId);
        ServiceDeleteInput serviceDeleteInput = createRendererRequestInput(commonId, serviceHandlerHeader);
        // Here build the regular service-list container from the temp-service-list
        ListenableFuture<ServiceDeleteOutput> renderer =
                this.rendererServiceOperations.serviceDelete(serviceDeleteInput,
                        new ServicesBuilder()
                                .setServiceName(commonId)
                                .setServiceAEnd(new ServiceAEndBuilder(tempService.getServiceAEnd()).build())
                                .setServiceZEnd(new ServiceZEndBuilder(tempService.getServiceZEnd()).build())
                                .setCommonId(commonId)
                                .build());
        Futures.addCallback(renderer, rendererCallback, executor);
        return new ServiceDeleteOutputBuilder()
                .setConfigurationResponseCommon(
                        new ConfigurationResponseCommonBuilder()
                                .setAckFinalIndicator(ResponseCodes.FINAL_ACK_NO)
                                .setRequestId(serviceDeleteInput
                                        .getServiceHandlerHeader()
                                        .getRequestId())
                                .setResponseCode(ResponseCodes.RESPONSE_OK)
                                .setResponseMessage("Renderer temp-service delete in progress")
                                .build())
                .build();
    }

    private ServiceDeleteOutput performRenderer(String serviceName, ServiceHandlerHeader serviceHandlerHeader,
            ServiceNotificationTypes notifType, Services service) {
        notification = new ServiceRpcResultShBuilder()
                .setNotificationType(new NotificationType(notifType))
                .setServiceName(serviceName)
                .setStatus(RpcStatusEx.Pending)
                .setStatusMessage("Service compliant, submitting temp service delete Request ...").build();
        sendNotifications(notification);
        FutureCallback<ServiceDeleteOutput> rendererCallback =
                new ServiceDeleteOutputFutureCallback(notifType, serviceName);
        ServiceDeleteInput serviceDeleteInput = createRendererRequestInput(serviceName, serviceHandlerHeader);
        ListenableFuture<ServiceDeleteOutput> renderer =
                this.rendererServiceOperations.serviceDelete(serviceDeleteInput, service);
        Futures.addCallback(renderer, rendererCallback, executor);
        ConfigurationResponseCommon value =
                new ConfigurationResponseCommonBuilder().setAckFinalIndicator(ResponseCodes.FINAL_ACK_NO)
                        .setRequestId(serviceDeleteInput.getServiceHandlerHeader().getRequestId())
                        .setResponseCode(ResponseCodes.RESPONSE_OK)
                        .setResponseMessage("Renderer service delete in progress").build();
        return new ServiceDeleteOutputBuilder().setConfigurationResponseCommon(value).build();
    }

    private ServiceDeleteInput createRendererRequestInput(String serviceName,
            ServiceHandlerHeader serviceHandlerHeader) {
        LOG.info("Mapping ServiceDeleteInput or TempServiceDelete to Renderer requests");
        return new ServiceDeleteInputBuilder().setServiceHandlerHeader(serviceHandlerHeader).setServiceName(serviceName)
                .build();
    }

    private static ServiceDeleteOutput returnRendererFailed() {
        ConfigurationResponseCommon configurationResponseCommon = new ConfigurationResponseCommonBuilder()
                .setAckFinalIndicator(ResponseCodes.FINAL_ACK_YES).setResponseCode(ResponseCodes.RESPONSE_FAILED)
                .setResponseMessage("Renderer service delete failed !").build();
        return new ServiceDeleteOutputBuilder().setConfigurationResponseCommon(configurationResponseCommon).build();
    }

    private Boolean validateParams(String serviceName, ServiceHandlerHeader serviceHandlerHeader, boolean temp) {
        boolean result = true;
        if (!checkString(serviceName)) {
            result = false;
            LOG.error("Service Name (common-id for Temp service) is not set");
        } else if (!temp && (serviceHandlerHeader == null)) {
            LOG.error("Service serviceHandlerHeader 'request-id' is not set");
            result = false;
        }
        return result;
    }

    private static boolean checkString(String value) {
        return ((value != null) && (value.compareTo("") != 0));
    }

    private final class ServiceDeleteOutputFutureCallback implements FutureCallback<ServiceDeleteOutput> {
        private final ServiceNotificationTypes notifType;
        private final String serviceName;
        String message = "";
        ServiceRpcResultSh notification = null;

        private ServiceDeleteOutputFutureCallback(ServiceNotificationTypes notifType, String serviceName) {
            this.notifType = notifType;
            this.serviceName = serviceName;
        }

        @Override
        public void onSuccess(ServiceDeleteOutput response) {
            if (response != null) {
                /**
                 * If PCE reply is received before timer expiration with a positive result, a
                 * service is created with admin and operational status 'down'.
                 */
                message = "Renderer replied to service delete Request !";
                LOG.info("Renderer replied to service delete Request : {}", response);
                notification = new ServiceRpcResultShBuilder().setNotificationType(new NotificationType(notifType))
                        .setServiceName(serviceName).setStatus(RpcStatusEx.Successful).setStatusMessage(message)
                        .build();
                sendNotifications(notification);
            } else {
                message = "Renderer service delete failed ";
                notification = new ServiceRpcResultShBuilder().setNotificationType(new NotificationType(notifType))
                        .setServiceName("")
                        .setStatus(RpcStatusEx.Failed).setStatusMessage(message).build();
                sendNotifications(notification);
            }
        }

        @Override
        public void onFailure(Throwable arg0) {
            LOG.error("Renderer service delete failed !");
            notification = new ServiceRpcResultShBuilder().setNotificationType(new NotificationType(notifType))
                    .setServiceName("")
                    .setStatus(RpcStatusEx.Failed)
                    .setStatusMessage("Renderer service delete request failed  : " + arg0.getMessage()).build();
            sendNotifications(notification);
        }
    }
}
