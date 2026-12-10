/*
 * Copyright © 2026 Orange, Inc. and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.opendaylight.transportpce.tapisbi.listener;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.opendaylight.mdsal.binding.api.NotificationPublishService;
import org.opendaylight.mdsal.binding.api.NotificationService.CompositeListener;
import org.opendaylight.transportpce.common.OperationResult;
import org.opendaylight.transportpce.networkmodel.service.NetworkModelService;
import org.opendaylight.transportpce.servicehandler.ServiceInput;
import org.opendaylight.transportpce.servicehandler.service.ServiceDataStoreOperations;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.servicehandler.rev261210.ServiceRpcResultSh.NotificationType;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.servicehandler.rev261210.ServiceRpcResultShBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.servicehandler.rev261210.TapiServiceNotificationTypes;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.tapisbi.rev260410.TapiSbiRendererRpcResultSp;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.ServiceNotificationTypes;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.state.types.rev191129.State;
import org.opendaylight.yang.gen.v1.http.org.openroadm.equipment.states.types.rev191129.AdminStates;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.ServiceCreateInput;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.ServiceCreateInputBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.ServiceRpcResult;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.ServiceRpcResultBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.service.list.Services;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.service.rpc.result.PathComputationResultBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.service.rpc.result.path.computation.result.AToZBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.service.rpc.result.path.computation.result.ZToABuilder;
import org.opendaylight.yang.gen.v1.nbi.notifications.rev230728.PublishNotificationProcessService;
import org.opendaylight.yang.gen.v1.nbi.notifications.rev230728.PublishNotificationProcessServiceBuilder;
import org.opendaylight.yang.gen.v1.nbi.notifications.rev230728.notification.process.service.ServiceAEndBuilder;
import org.opendaylight.yang.gen.v1.nbi.notifications.rev230728.notification.process.service.ServiceZEndBuilder;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.Uuid;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Calls to listen to TAPI SBI Renderer notifications.
 *
 *
 */
@Component(service = {TapiSbiRendererNotificationHandler.class})
public class TapiSbiRendererNotificationHandler {

    private static final String PUBLISHER = "TapiSbiRendererListener";
    private static final Logger LOG = LoggerFactory.getLogger(TapiSbiRendererNotificationHandler.class);
    private Uuid serviceUuid;
    private TapiSbiRendererRpcResultSp tapiSbiServiceRpcResultSp;
    private ServiceDataStoreOperations serviceDataStoreOperations;
    private static ServiceInput input = null;
//    private PCEServiceWrapper pceServiceWrapper;
    private NotificationPublishService notificationPublishService;
//    private final NetworkModelService networkModelService;
    private static Boolean tempService = false;

    @Activate
    public TapiSbiRendererNotificationHandler(@Reference NotificationPublishService notificationPublishService,
            @Reference NetworkModelService networkModelService, @Reference ServiceDataStoreOperations sdo) {

//        this.pceServiceWrapper = new PCEServiceWrapper(pathComputationService, notificationPublishService);
        this.notificationPublishService = notificationPublishService;
        this.serviceDataStoreOperations = sdo;
//        this.networkModelService = networkModelService;

    }

    public CompositeListener getCompositeListener() {
        return new CompositeListener(Set.of(
            new CompositeListener.Component<>(TapiSbiRendererRpcResultSp.class, this::onTapiSbiRendererRpcResultSp)));
    }

    private void onTapiSbiRendererRpcResultSp(TapiSbiRendererRpcResultSp notification) {
        LOG.info("Renderer '{}' Notification received, checking if ServiceRpcResultSp already wired",
            notification.getNotificationType().getName());
        if (compareServiceRpcResultSp(notification)) {
            LOG.warn("ServiceRpcResultSp already wired !");
            return;
        }
        tapiSbiServiceRpcResultSp = notification;
        this.serviceUuid = getUuidFromInput(notification.getServiceName());
        int notifType = tapiSbiServiceRpcResultSp.getNotificationType().getIntValue();
        LOG.info("Renderer '{}' Notification received : {} with ServiceName = {}, and notiftype = {}",
            tapiSbiServiceRpcResultSp.getNotificationType().getName(), notification,
            tapiSbiServiceRpcResultSp.getServiceName(),
            notifType);

        switch (notifType) {
            /* tapi-service-implementation-request. */
            case 6:
                onServiceImplementationResult(notification);
                break;
            /* tapi-service-delete. */
            case 7:
                onServiceDeleteResult(notification);
                break;
            default:
                break;
        }
    }

    /**
     * Process service implementation result for serviceName.
     *
     * @param notification RendererRpcResultSp
     */
    private void onServiceImplementationResult(TapiSbiRendererRpcResultSp notification) {
        LOG.info("TapiSbiRendererListener : Notification {} received with status message = {}",
            tapiSbiServiceRpcResultSp.getNotificationType().getName(), tapiSbiServiceRpcResultSp.getStatusMessage());
        switch (tapiSbiServiceRpcResultSp.getStatus()) {
            case Successful:
                if (this.serviceUuid != null) {
                    onSuccededServiceImplementation(notification);
                }
                break;
            case Failed:
                onFailedServiceImplementation(notification.getServiceName());
                break;
            case  Pending:
                LOG.warn("Tapi SBI Service Implementation still pending according to RpcStatusEx");
                break;
            default:
                LOG.warn("Tapi SBI Service Implementation has an unknown RpcStatusEx code");
                break;
        }
    }

    /**
     * Process service delete result for serviceName.
     *
     * @param notification TapiSbiRendererRpcResultSp
     */
    private void onServiceDeleteResult(TapiSbiRendererRpcResultSp notification) {
        switch (tapiSbiServiceRpcResultSp.getStatus()) {
            case Successful:
                // TODO: Provide implementation : see if something required
                break;
            case Failed:
                LOG.error("Renderer service delete failed !");
                Services service = serviceDataStoreOperations.getService(input.getServiceName()).orElseThrow();
                sendNbiNotification(new PublishNotificationProcessServiceBuilder()
                        .setServiceName(service.getServiceName())
                        .setServiceAEnd(new ServiceAEndBuilder(service.getServiceAEnd()).build())
                        .setServiceZEnd(new ServiceZEndBuilder(service.getServiceZEnd()).build())
                        .setCommonId(service.getCommonId())
                        .setIsTempService(false)
                        .setConnectionType(service.getConnectionType())
                        .setResponseFailed("Renderer service delete failed !")
                        .setMessage("ServiceDelete request failed ...")
                        .setOperationalState(service.getOperationalState())
                        .setPublisherName(PUBLISHER)
                        .build());
                return;
            case Pending:
                LOG.warn("Renderer service delete returned a Pending RpcStatusEx code!");
                return;
            default:
                LOG.error("Renderer service delete returned an unknown RpcStatusEx code!");
                return;
        }
        LOG.info("Service '{}' deleted !", notification.getServiceName());
        if (input == null) {
            LOG.error("ServiceInput parameter is null !");
            return;
        }
        LOG.info("sending PCE cancel resource reserve for '{}'", input.getServiceName());
        //TODO: see if needed in the scope of TAPI-SBI where the service is created and deleted in SouthBound Controller
//        this.pceServiceWrapper.cancelPCEResource(input.getServiceName(),
//                ServiceNotificationTypes.ServiceDeleteResult);
        sendServiceHandlerNotification(notification, TapiServiceNotificationTypes.TapiServiceDeleteResult);
    }

    /**
     * Process succeeded service implementation for service.
     *
     * @param notification RendererRpcResultSp
     */
    private void onSuccededServiceImplementation(TapiSbiRendererRpcResultSp notification) {
        LOG.info("Service implemented !");
        if (serviceDataStoreOperations == null) {
            LOG.debug("serviceDataStoreOperations is null");
            return;
        }

        PublishNotificationProcessServiceBuilder nbiNotificationBuilder =
            new PublishNotificationProcessServiceBuilder()
                .setServiceAEnd(new ServiceAEndBuilder(input.getServiceAEnd()).build())
                .setServiceZEnd(new ServiceZEndBuilder(input.getServiceZEnd()).build())
                .setPublisherName(PUBLISHER);
        String serviceTemp = "";
        if (tempService) {
            nbiNotificationBuilder.setCommonId(input.getCommonId()).setConnectionType(input.getConnectionType());
            nbiNotificationBuilder.setIsTempService(true);
            if (input.getServiceName() != null) {
                nbiNotificationBuilder.setServiceName(input.getServiceName());
            }
            OperationResult operationResult = serviceDataStoreOperations.modifyTempService(
                    tapiSbiServiceRpcResultSp.getServiceName(), State.InService, AdminStates.InService);
            serviceTemp = "Temp ";
            if (operationResult.isSuccess()) {
                ServiceRpcResult serviceRpcResult = sendServiceRpcResultNotification(notification,
                    ServiceNotificationTypes.ServiceCreateResult);
                sendNbiNotification(nbiNotificationBuilder
                    .setResponseFailed("")
                    .setMessage("Temp Service implemented")
                    .setAToZ(
                        new org.opendaylight.yang.gen.v1.nbi.notifications.rev230728.notification.process.service
                                .AToZBuilder()
                            .setFrequency(serviceRpcResult.getPathComputationResult().getAToZ().getFrequency())
                            .setWidth(serviceRpcResult.getPathComputationResult().getAToZ().getWidth())
                            .setOpticalOperationalMode(serviceRpcResult.getPathComputationResult()
                                        .getAToZ().getOpticalOperationalMode())
                            // TODO: add GNSR, OSNR, min/max output powers
                            .build())
                    .setZToA(
                        new org.opendaylight.yang.gen.v1.nbi.notifications.rev230728.notification.process.service
                                .ZToABuilder()
                            .setFrequency(serviceRpcResult.getPathComputationResult().getZToA().getFrequency())
                            .setWidth(serviceRpcResult.getPathComputationResult().getZToA().getWidth())
                            .setOpticalOperationalMode(serviceRpcResult.getPathComputationResult()
                                        .getZToA().getOpticalOperationalMode())
                            // TODO: add GNSR, OSNR, min/max output powers
                            .build())
                    .setOperationalState(State.InService)
                    .build());
                LOG.debug("For the Temp service, sending notification on service-result-rpc");
                return;
            }
        } else {
            // Here the service is implemented and the tempService has to be deleted if present
            nbiNotificationBuilder.setServiceName(input.getServiceName()).setConnectionType(input.getConnectionType());
            // Make sure temp-service is false
            nbiNotificationBuilder.setIsTempService(false);
            String commonId = input.getCommonId();
            if (commonId != null) {
                nbiNotificationBuilder.setCommonId(commonId);
                if (serviceDataStoreOperations.getTempService(commonId).isPresent()) {
                    LOG.info("Temp-service exists with the common-Id {}", commonId);
                    // Delete the common-id from this temp-service-list here
                    OperationResult tempServiceListDelete = serviceDataStoreOperations.deleteTempService(commonId);
                    //TODO: Also need to delete the service-path from the transportpce-service-path list
                    serviceDataStoreOperations.deleteServicePath(commonId);
                    LOG.info("Result for temp-service-list with {} is {}", commonId, tempServiceListDelete);
                }
            }
            OperationResult operationResult = serviceDataStoreOperations.modifyService(
                    tapiSbiServiceRpcResultSp.getServiceName(), State.InService, AdminStates.InService);
            if (operationResult.isSuccess()) {
                sendNbiNotification(nbiNotificationBuilder
                    .setResponseFailed("")
                    .setMessage("Service implemented !")
                    .setOperationalState(State.InService)
                    .build());
                LOG.info("TapiSbiRendererNotificationHandler call sendServiceHandlerNotification");
                sendServiceHandlerNotification(notification, TapiServiceNotificationTypes.TapiServiceCreateResult);
                return;
            }
        }
        LOG.warn("{} Service status not updated in datastore !", serviceTemp);
        sendNbiNotification(nbiNotificationBuilder
            .setResponseFailed(serviceTemp + "Service status not updated in datastore !")
            .setMessage("ServiceCreate request failed ...")
            .setOperationalState(State.OutOfService)
            .build());
    }

    /**
     * Process failed service implementation for serviceName.
     *
     * @param serviceName String
     */
    private void onFailedServiceImplementation(String serviceName) {
        LOG.error("Renderer implementation failed !");
        Services service = serviceDataStoreOperations.getService(input.getServiceName()).orElseThrow();
        sendNbiNotification(new PublishNotificationProcessServiceBuilder()
                .setServiceName(service.getServiceName())
                .setServiceAEnd(new ServiceAEndBuilder(service.getServiceAEnd()).build())
                .setServiceZEnd(new ServiceZEndBuilder(service.getServiceZEnd()).build())
                .setCommonId(service.getCommonId())
                .setConnectionType(service.getConnectionType())
                .setIsTempService(false)
                .setResponseFailed("Renderer implementation failed !")
                .setMessage("ServiceCreate request failed ...")
                .setOperationalState(service.getOperationalState())
                .setPublisherName(PUBLISHER)
                .build());
        OperationResult deleteServicePathOperationResult =
                serviceDataStoreOperations.deleteServicePath(serviceName);
        if (!deleteServicePathOperationResult.isSuccess()) {
            LOG.warn("Service path was not removed from datastore!");
        }
        OperationResult deleteServiceOperationResult;
        String serviceType = "";
        if (tempService) {
            deleteServiceOperationResult = serviceDataStoreOperations.deleteTempService(serviceName);
            serviceType = "Temp ";
        } else {
            deleteServiceOperationResult = serviceDataStoreOperations.deleteService(serviceName);
        }
        if (!deleteServiceOperationResult.isSuccess()) {
            LOG.warn("{}Service was not removed from datastore!", serviceType);
        }
    }

    @SuppressFBWarnings(
            value = "ES_COMPARING_STRINGS_WITH_EQ",
            justification = "false positives, not strings but real object references comparisons")
    private Boolean compareServiceRpcResultSp(TapiSbiRendererRpcResultSp notification) {
        if (tapiSbiServiceRpcResultSp == null) {
            return false;
        }
        if (tapiSbiServiceRpcResultSp.getNotificationType() != notification.getNotificationType()) {
            return false;
        }
        if (tapiSbiServiceRpcResultSp.getServiceName() != notification.getServiceName()) {
            return false;
        }
        if (tapiSbiServiceRpcResultSp.getStatus() != notification.getStatus()) {
            return false;
        }
        return tapiSbiServiceRpcResultSp.getStatusMessage() == notification.getStatusMessage();
    }

    /**
     * Create and send service handler notification.
     *
     * @param notification TapiSbiRendererRpcResultSp
     * @param type ServiceNotificationTypes
     */
    private void sendServiceHandlerNotification(
            TapiSbiRendererRpcResultSp notification, TapiServiceNotificationTypes type) {
        try {
            ServiceRpcResultShBuilder serviceHandlerNotificationBldr = new ServiceRpcResultShBuilder()
                    .setAToZDirection(notification.getAToZDirection())
                    .setZToADirection(notification.getZToADirection())
                    .setCdServiceId(notification.getCdServiceId())
                    .setCrossDomain(notification.getCrossDomain())
                    .setServiceName(notification.getServiceName())
                    .setStatus(notification.getStatus())
                    .setStatusMessage(notification.getStatusMessage())
                    .setNotificationType(new NotificationType(type));
            if (notification.getCrossDomain() != null && notification.getCrossDomain()) {
                serviceHandlerNotificationBldr.setCrossDomainService(notification.getCrossDomainService());
            }
            LOG.debug("Service update in datastore OK, send notification {}", serviceHandlerNotificationBldr.build());
            notificationPublishService.putNotification(serviceHandlerNotificationBldr.build());
        } catch (InterruptedException e) {
            LOG.warn("Something went wrong while sending notification for service {}",
                    tapiSbiServiceRpcResultSp.getServiceName(), e);
            Thread.currentThread().interrupt();
        }
    }

    private ServiceRpcResult sendServiceRpcResultNotification(
            TapiSbiRendererRpcResultSp notification, ServiceNotificationTypes type) {
        try {
            ServiceRpcResult serviceRpcResult = new ServiceRpcResultBuilder()
                    .setServiceName(notification.getServiceName())
                    .setNotificationType(type)
                    .setStatusMessage(notification.getStatusMessage())
                    .setCommonId(notification.getCommonId())
                    .setPathComputationResult(new PathComputationResultBuilder()
                            .setAToZ(new AToZBuilder()
                                            .setFrequency(notification
                                                            .getAToZDirection()
                                                            .getCentralFrequency())
                                            .setWidth(notification
                                                            .getAToZDirection()
                                                            .getWidth())
                                            .setOpticalOperationalMode(notification.getAToZDirection()
                                                .getZendOpticalOperationalMode())
                                            // TODO: also set the GNSR, OSNR, power values
                                            .build())
                            .setZToA(new ZToABuilder()
                                            .setFrequency(notification
                                                            .getZToADirection()
                                                            .getCentralFrequency())
                                            .setWidth(notification
                                                            .getZToADirection()
                                                            .getWidth())
                                            .setOpticalOperationalMode(notification.getAToZDirection()
                                                .getAendOpticalOperationalMode())
                                            // TODO: also set the GNSR, OSNR, power values
                                            .build())
                            .build())
                    .build();
            LOG.info("Sending the notification for service-rpc-result {}", serviceRpcResult);
            notificationPublishService.putNotification(serviceRpcResult);
            return serviceRpcResult;
        } catch (InterruptedException e) {
            LOG.warn("Something went wrong while sending notification for service {}",
                    tapiSbiServiceRpcResultSp.getServiceName(), e);
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private Uuid getUuidFromInput(String inString) {
        if (inString == null) {
            return null;
        }
        Uuid outUuid;
        Pattern uuidRegex =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
        if (uuidRegex.matcher(inString).matches()) {
            outUuid = new Uuid(inString);
        } else {
            outUuid = new Uuid(UUID.nameUUIDFromBytes(inString.getBytes(StandardCharsets.UTF_8)).toString());
        }
        return outUuid;
    }

    /**
     * Send notification to NBI notification in order to publish message.
     *
     * @param service PublishNotificationService
     */
    private void sendNbiNotification(PublishNotificationProcessService service) {
        try {
            notificationPublishService.putNotification(service);
        } catch (InterruptedException e) {
            LOG.warn("Cannot send notification to nbi", e);
            Thread.currentThread().interrupt();
        }
    }

    public void setServiceUuid(Uuid serviceUuid) {
        this.serviceUuid = serviceUuid;
    }

    public static void setServiceInput(ServiceInput serviceInput) {
        if (serviceInput != null) {
            ServiceCreateInput sci = new ServiceCreateInputBuilder(serviceInput.getServiceCreateInput()).build();
            input = new ServiceInput(sci);
        } else {
            input = null;
        }
    }

    public static void setTempService(Boolean tempServ) {
        tempService = tempServ;
    }
}
