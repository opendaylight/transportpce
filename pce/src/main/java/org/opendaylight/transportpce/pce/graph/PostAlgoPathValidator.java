/*
 * Copyright © 2017 AT&T, Inc. and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */

package org.opendaylight.transportpce.pce.graph;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jgrapht.GraphPath;
import org.opendaylight.mdsal.common.api.LogicalDatastoreType;
import org.opendaylight.transportpce.common.InstanceIdentifiers;
import org.opendaylight.transportpce.common.StringConstants;
import org.opendaylight.transportpce.common.catalog.CatalogConstant;
import org.opendaylight.transportpce.common.catalog.CatalogConstant.CatalogNodeType;
import org.opendaylight.transportpce.common.catalog.CatalogUtils;
import org.opendaylight.transportpce.common.device.observer.EventSubscriber;
import org.opendaylight.transportpce.common.device.observer.Subscriber;
import org.opendaylight.transportpce.common.fixedflex.GridConstant;
import org.opendaylight.transportpce.common.fixedflex.GridUtils;
import org.opendaylight.transportpce.common.network.NetworkTransactionService;
import org.opendaylight.transportpce.pce.PceSendingPceRPCs;
import org.opendaylight.transportpce.pce.constraints.PceConstraints;
import org.opendaylight.transportpce.pce.constraints.PceConstraints.ResourcePair;
import org.opendaylight.transportpce.pce.frequency.FrequencySelectionFactory;
import org.opendaylight.transportpce.pce.frequency.Select;
import org.opendaylight.transportpce.pce.input.ClientInput;
import org.opendaylight.transportpce.pce.networkanalyzer.PceLink;
import org.opendaylight.transportpce.pce.networkanalyzer.PceNode;
import org.opendaylight.transportpce.pce.networkanalyzer.PceResult;
import org.opendaylight.transportpce.pce.spectrum.assignment.Assign;
import org.opendaylight.transportpce.pce.spectrum.assignment.AssignSpectrumHighToLow;
import org.opendaylight.transportpce.pce.spectrum.assignment.Range;
import org.opendaylight.transportpce.pce.spectrum.centerfrequency.CenterFrequencyGranularityCollection;
import org.opendaylight.transportpce.pce.spectrum.centerfrequency.Collection;
import org.opendaylight.transportpce.pce.spectrum.index.Base;
import org.opendaylight.transportpce.pce.spectrum.index.BaseFrequency;
import org.opendaylight.transportpce.pce.spectrum.index.SpectrumIndex;
import org.opendaylight.transportpce.pce.spectrum.slot.CapabilityCollection;
import org.opendaylight.transportpce.pce.spectrum.slot.McCapability;
import org.opendaylight.transportpce.pce.spectrum.slot.McCapabilityCollection;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PceConstraintMode;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.SpectrumAssignment;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.SpectrumAssignmentBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.link.types.rev241213.RatioDB;
import org.opendaylight.yang.gen.v1.http.org.openroadm.network.topology.rev250530.TerminationPoint1;
import org.opendaylight.yang.gen.v1.http.org.openroadm.network.types.rev250530.OpenroadmLinkType;
import org.opendaylight.yang.gen.v1.http.org.openroadm.network.types.rev250530.OpenroadmNodeType;
import org.opendaylight.yang.gen.v1.http.org.openroadm.operational.mode.catalog.rev250530.operational.mode.transponder.parameters.Penalties;
import org.opendaylight.yang.gen.v1.http.org.openroadm.operational.mode.catalog.rev250530.operational.mode.transponder.parameters.PenaltiesKey;
import org.opendaylight.yang.gen.v1.http.org.openroadm.otn.common.types.rev250530.OpucnTribSlotDef;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.cd.services.impairment.parameters.AToZImpairmentsBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.cd.services.impairment.parameters.ZToAImpairmentsBuilder;
import org.opendaylight.yang.gen.v1.urn.ietf.params.xml.ns.yang.ietf.network.rev180226.NodeId;
import org.opendaylight.yang.gen.v1.urn.ietf.params.xml.ns.yang.ietf.network.topology.rev180226.LinkId;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.Uuid;
import org.opendaylight.yangtools.binding.DataObjectIdentifier;
import org.opendaylight.yangtools.yang.common.Decimal64;
import org.opendaylight.yangtools.yang.common.Uint16;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

public class PostAlgoPathValidator {
    /* Logging. */
    private static final Logger LOG = LoggerFactory.getLogger(PostAlgoPathValidator.class);

    public static final Long CONST_OSNR = 1L;
    public static final double SYS_MARGIN = 0;

    private Double tpceCalculatedMargin = 0.0;
    private final NetworkTransactionService networkTransactionService;
    private final BitSet spectrumConstraint;
    private final ClientInput clientInput;
    private String aendOperationalMode ;
    private String zendOperationalMode;
    private String pceOperMode;
    // Storage of impairment result (OpenROADM domains) for each KorderPath (FirstKey)
    // and each domains (2NdKey is domain order).
    private Map<Integer, AToZImpairmentsBuilder> atoZSubPathImpairments = new HashMap<>();
    private Map<Integer, ZToAImpairmentsBuilder> ztoASubPathImpairments = new HashMap<>();

    public PostAlgoPathValidator(NetworkTransactionService networkTransactionService, BitSet spectrumConstraint,
            ClientInput clientInput) {
        this.networkTransactionService = networkTransactionService;
        this.spectrumConstraint = spectrumConstraint;
        this.clientInput = clientInput;
    }

    @SuppressWarnings("fallthrough")
    @SuppressFBWarnings(
        value = "SF_SWITCH_FALLTHROUGH",
        justification = "intentional fallthrough")
    public PceResult checkPath(GraphPath<String, PceGraphEdge> path, Map<NodeId, PceNode> allPceNodes,
            Map<LinkId, PceLink> allPceLinks, PceResult pceResult, PceConstraints pceHardConstraints,
            String serviceType, PceConstraintMode mode, boolean isPartialPath,
            PceGraphEdge precedingEdge, PceGraphEdge followingEdge, Integer npathorder) {
        LOG.info("path = {}", path);
        // check if the path is empty
        if (path.getEdgeList().isEmpty()) {
            return pceResult;
        }
        int spectralWidthSlotNumber =
            GridConstant.SPECTRAL_WIDTH_SLOT_NUMBER_MAP.getOrDefault(serviceType, GridConstant.NB_SLOTS_100G);
        SpectrumAssignment spectrumAssignment = null;
        //variable to deal with 1GE (Nb=1) and 10GE (Nb=10) cases
        switch (serviceType) {
            case StringConstants.SERVICE_TYPE_OTUC2:
            case StringConstants.SERVICE_TYPE_OTUC3:
            case StringConstants.SERVICE_TYPE_OTUC4:
            case StringConstants.SERVICE_TYPE_400GE:
                spectralWidthSlotNumber =
                    GridConstant.SPECTRAL_WIDTH_SLOT_NUMBER_MAP.getOrDefault(serviceType, GridConstant.NB_SLOTS_400G);
            //fallthrough
            case StringConstants.SERVICE_TYPE_100GE_T:
            case StringConstants.SERVICE_TYPE_OTU4:
            case StringConstants.SERVICE_TYPE_OTHER:
                LOG.info("PostAlgoValidator, checkPath, calling getSpectrumAssignment with spectralWidthSlotNber = {}",
                    spectralWidthSlotNumber);
                BitSet spectrumOccupation = null;
                Subscriber subscriber = new EventSubscriber();
                SpectrumUsage spectrumUsage = computeSpectrumOccupation(path, allPceNodes, spectralWidthSlotNumber,
                    subscriber, new CenterFrequencyGranularityCollection(50));
                spectrumOccupation = spectrumUsage.spectrumOccupation;
                //spectrumAssignment = getSpectrumAssignment(path, allPceNodes, spectralWidthSlotNumber, subscriber);
                spectrumAssignment = computeBestSpectrumAssignment(spectrumOccupation,
                    clientInput.slotWidth(spectralWidthSlotNumber),
                    spectrumUsage.centerFrequencyGranularityCollection().slots(GridConstant.GRANULARITY),
                    true, spectrumUsage.subscriber);
                pceResult.setServiceType(serviceType);
                if (spectrumAssignment.getBeginIndex().equals(Uint16.ZERO)
                        && spectrumAssignment.getStopIndex().equals(Uint16.ZERO)) {
                    pceResult.error(subscriber.last(Level.ERROR, "No frequencies available."));
                    pceResult.setLocalCause(PceResult.LocalCause.NO_PATH_EXISTS);
                    return pceResult;
                }
                if (spectrumAssignment.getFlexGrid()) {
                    LOG.debug("Spectrum assignment flexgrid mode");
                    pceResult.setResultWavelength(GridConstant.IRRELEVANT_WAVELENGTH_NUMBER);
                } else {
                    LOG.debug("Spectrum assignment fixedgrid mode");
                    pceResult.setResultWavelength(
                        GridUtils.getWaveLengthIndexFromSpectrumAssigment(spectrumAssignment.getBeginIndex().toJava()));
                }
                pceResult.setMinFreq(GridUtils.getStartFrequencyFromIndex(spectrumAssignment.getBeginIndex().toJava()));
                pceResult.setMaxFreq(GridUtils.getStopFrequencyFromIndex(spectrumAssignment.getStopIndex().toJava()));
                LOG.debug("In PostAlgoPathValidator: spectrum assignment found {} for path {} from BitSet {}",
                    spectrumAssignment, path, spectrumOccupation);
                // Check the OSNR
                CatalogUtils cu = new CatalogUtils(networkTransactionService);
                if (cu.isCatalogFilled()) {
                    if (!isPartialPath) {
                        double margin1 = checkOSNR(path, allPceNodes, allPceLinks, serviceType,
                                StringConstants.SERVICE_DIRECTION_AZ, cu, precedingEdge, followingEdge);
                        double margin2 = checkOSNR(path, allPceNodes, allPceLinks, serviceType,
                                StringConstants.SERVICE_DIRECTION_ZA, cu, precedingEdge, followingEdge);
                        if (margin1 < 0 || margin2 < 0 || margin1 == Double.NEGATIVE_INFINITY
                                || margin2 == Double.NEGATIVE_INFINITY) {
                            pceResult.error("OSNR out of range (%s - %s)".formatted(margin1, margin2));
                            pceResult.setLocalCause(PceResult.LocalCause.OUT_OF_SPEC_OSNR);
                            return pceResult;
                        }
                        this.tpceCalculatedMargin = Math.min(margin1, margin2);
                        LOG.info(
                            "In PostAlgoPathValidator: Min margin estimated by tpce on AtoZ and ZtoA path is of  {} dB",
                            this.tpceCalculatedMargin);
                    } else {
                        this.atoZSubPathImpairments.put(npathorder,
                                checkOSNRaz(path, allPceNodes, allPceLinks, serviceType, cu,
                                    precedingEdge,followingEdge));
                        this.atoZSubPathImpairments.get(npathorder)
                            .setSectionAvailableFreqMap(toByteArray(spectrumOccupation))
                            .setLatency(Decimal64.valueOf(getLatency(path), RoundingMode.HALF_UP));
                        this.ztoASubPathImpairments.put(npathorder,
                            checkOSNRza(path, allPceNodes, allPceLinks, serviceType, cu,
                                precedingEdge,followingEdge));
                        this.ztoASubPathImpairments.get(npathorder)
                            .setSectionAvailableFreqMap(toByteArray(spectrumOccupation))
                            .setLatency(Decimal64.valueOf(getLatency(path), RoundingMode.HALF_UP));
                    }
                } else {
                    this.tpceCalculatedMargin = 0.0;
                    LOG.info("In PostAlgoPathValidator: Operational mode Catalog not filled, delegate OSNR calculation"
                        + " to GNPy and margin set to 0");
                }
                // Check if MaxLatency is defined in the hard constraints
                if (pceHardConstraints.getMaxLatency() != -1
                        && !checkLatency(pceHardConstraints.getMaxLatency(), path)) {
                    pceResult.error("Latency is too high according to pce hard constraints.");
                    pceResult.setLocalCause(PceResult.LocalCause.TOO_HIGH_LATENCY);
                    return pceResult;
                }
                // Check if nodes are included in the hard constraints
                if (!checkInclude(path, pceHardConstraints, mode)) {
                    pceResult.error("Nodes in path are not included in pce hard constraints.");
                    pceResult.setLocalCause(PceResult.LocalCause.HD_NODE_INCLUDE);
                    return pceResult;
                }
                // TODO here other post algo validations can be added
                // more data can be sent to PceGraph module via PceResult structure if required
                pceResult.success();
                pceResult.setLocalCause(PceResult.LocalCause.NONE);
                LOG.info("PAPV step7");
                return pceResult;
            case StringConstants.SERVICE_TYPE_100GE_M:
            case StringConstants.SERVICE_TYPE_10GE:
            case StringConstants.SERVICE_TYPE_1GE:
                int tribSlotNb = Map.of(
                        StringConstants.SERVICE_TYPE_100GE_M, 20,
                        StringConstants.SERVICE_TYPE_10GE, 8,
                        StringConstants.SERVICE_TYPE_1GE, 1)
                    .get(serviceType);
                pceResult.error("An unknown error occurred while trying to find the spectrum assignment.");
                pceResult.setServiceType(serviceType);
                Map<String, List<Uint16>> tribSlot = chooseTribSlot(path, allPceNodes, tribSlotNb);
                Map<String, Uint16> tribPort = chooseTribPort(path, allPceNodes, tribSlot,
                        tribSlotNb);
                if (tribSlot == null || tribPort == null) {
                    if (this.pceOperMode.equals(PceSendingPceRPCs.TAPI_PCE_OPER_MODE)) {
                        pceResult.success();
                        LOG.info("In PostAlgoPathValidator: did not found TribPort and tribSlot but skipped it as for"
                            + "TAPI PCE OPER MODE tribPort and tribSlot do not need to be qualified");
                        return pceResult;
                    } else {
                        pceResult.error("no trib-port/trib-slot found :Unsupported service type %s"
                                .formatted(serviceType));
                        LOG.warn("In PostAlgoPathValidator did not succed finding trib-port/slot for serviceType {}, "
                            + "found {}", serviceType, path);
                        return pceResult;
                    }
                }
                List<OpucnTribSlotDef> resultTribPortTribSlot = getMinMaxTpTs(tribPort, tribSlot);
                if (resultTribPortTribSlot.isEmpty()) {
                    pceResult.success();
                    return pceResult;
                }
                if (resultTribPortTribSlot.get(0) != null && resultTribPortTribSlot.get(1) != null) {
                    pceResult.setResultTribPortTribSlot(resultTribPortTribSlot);
                    pceResult.success();
                    LOG.info("In PostAlgoPathValidator: found TribPort {} - tribSlot {} - tribSlotNb {}",
                        tribPort, tribSlot, tribSlotNb);
                }
                return pceResult;
            case StringConstants.SERVICE_TYPE_ODU4:
            case StringConstants.SERVICE_TYPE_ODUC2:
            case StringConstants.SERVICE_TYPE_ODUC3:
            case StringConstants.SERVICE_TYPE_ODUC4:
            case StringConstants.SERVICE_TYPE_100GE_S:
                pceResult.success();
                pceResult.setServiceType(serviceType);
                LOG.info("In PostAlgoPathValidator: ODU4/ODUCn path found {}", path);
                return pceResult;
            default:
                pceResult.error("Unsupported service type %s".formatted(serviceType));
                LOG.warn("In PostAlgoPathValidator checkPath: unsupported serviceType {} found {}",
                    serviceType, path);
                return pceResult;
        }
    }

    // Check the latency
    private boolean checkLatency(Long maxLatency, GraphPath<String, PceGraphEdge> path) {
        double latency = 0;
        for (PceGraphEdge edge : path.getEdgeList()) {
            if (edge.link() == null || edge.link().getLatency() == null) {
                LOG.warn("- In checkLatency: the link {} does not contain latency field", edge.link().getLinkId());
                return false;
            }
            latency += edge.link().getLatency();
            LOG.debug("- In checkLatency: latency of {} = {} units", edge.link().getLinkId(), latency);
        }
        return (latency < maxLatency);
    }

    // Get the latency
    private double getLatency(GraphPath<String, PceGraphEdge> path) {
        double latency = 0;
        for (PceGraphEdge edge : path.getEdgeList()) {
            if (edge.link() == null || edge.link().getLatency() == null) {
                LOG.warn("- In checkLatency: the link {} does not contain latency field", edge.link().getLinkId());
                return -1;
            }
            latency += edge.link().getLatency();
            LOG.debug("- In checkLatency: latency of {} = {} units", edge.link().getLinkId(), latency);
        }
        return latency;
    }

    // Check the inclusion if it is defined in the hard constraints
    //TODO: remove this checkstyle false positive warning when the checkstyle bug will be fixed
    private boolean checkInclude(GraphPath<String, PceGraphEdge> path, PceConstraints pceHardConstraintsInput,
            PceConstraintMode mode) {
        List<ResourcePair> listToInclude = pceHardConstraintsInput.getListToInclude();
        if (listToInclude.isEmpty()) {
            return true;
        }
        List<PceGraphEdge> pathEdges = path.getEdgeList();
        LOG.debug(" in checkInclude vertex list: [{}]", path.getVertexList());
        LOG.debug("listToInclude = {}", listToInclude);
        List<String> listOfElementsSubNode = new ArrayList<>();
        listOfElementsSubNode.add(pathEdges.get(0).link().getsourceNetworkSupNodeId());
        listOfElementsSubNode.addAll(
            listOfElementsBuild(pathEdges, PceConstraints.ResourceType.NODE, pceHardConstraintsInput));
        List<String> listOfElementsCLLI = new ArrayList<>();
        listOfElementsCLLI.add(pathEdges.get(0).link().getsourceCLLI());
        listOfElementsCLLI.addAll(
            listOfElementsBuild(pathEdges, PceConstraints.ResourceType.CLLI, pceHardConstraintsInput));
        List<String> listOfElementsSRLG = new ArrayList<>();
        // first link is XPONDEROUTPUT, no SRLG for it
        listOfElementsSRLG.add("NONE");
        listOfElementsSRLG.addAll(
            listOfElementsBuild(pathEdges, PceConstraints.ResourceType.SRLG, pceHardConstraintsInput));
        // validation: check each type for each element
        LOG.debug("listOfElementsSubNode = {}", listOfElementsSubNode);
        return switch (mode) {
            case Loose -> listOfElementsSubNode
                .containsAll(listToInclude.stream()
                    .filter(rp -> PceConstraints.ResourceType.NODE.equals(rp.getType()))
                    .map(ResourcePair::getName).collect(Collectors.toList()));
            case Strict -> listOfElementsSubNode
                .equals(listToInclude.stream()
                    .filter(rp -> PceConstraints.ResourceType.NODE.equals(rp.getType()))
                    .map(ResourcePair::getName).collect(Collectors.toList()));
        }
            && listOfElementsSRLG.containsAll(
                listToInclude
                    .stream().filter(rp -> PceConstraints.ResourceType.SRLG.equals(rp.getType()))
                    .map(ResourcePair::getName).collect(Collectors.toList()))
            && listOfElementsCLLI.containsAll(
                listToInclude
                    .stream().filter(rp -> PceConstraints.ResourceType.CLLI.equals(rp.getType()))
                    .map(ResourcePair::getName).collect(Collectors.toList()));
    }

    private List<String> listOfElementsBuild(List<PceGraphEdge> pathEdges, PceConstraints.ResourceType type,
            PceConstraints pceHardConstraints) {
        Set<String> listOfElements = new LinkedHashSet<>();
        for (PceGraphEdge link : pathEdges) {
            switch (type) {
                case NODE:
                    listOfElements.add(link.link().getdestNetworkSupNodeId());
                    break;
                case CLLI:
                    listOfElements.add(link.link().getdestCLLI());
                    break;
                case SRLG:
                    if (link.link().getlinkType() != OpenroadmLinkType.ROADMTOROADM) {
                        listOfElements.add("NONE");
                        break;
                    }
                    // srlg of link is List<Long>. But in this algo we need string representation of
                    // one SRLG
                    // this should be any SRLG mentioned in include constraints if any of them if
                    // mentioned
                    boolean found = false;
                    for (Long srlg : link.link().getsrlgList()) {
                        String srlgStr = String.valueOf(srlg);
                        if (pceHardConstraints.getSRLGnames().contains(srlgStr)) {
                            listOfElements.add(srlgStr);
                            LOG.info("listOfElementsBuild. FOUND SRLG {} in link {}", srlgStr, link.link());
                            found = true;
                        }
                    }
                    if (!found) {
                        // there is no specific srlg to include. thus add to list just the first one
                        listOfElements.add("NONE");
                    }
                    break;
                default:
                    LOG.debug("listOfElementsBuild unsupported resource type");
            }
        }
        return new ArrayList<>(listOfElements);
    }

    private Map<String, Uint16> chooseTribPort(GraphPath<String, PceGraphEdge> path, Map<NodeId, PceNode> allPceNodes,
                Map<String, List<Uint16>> tribSlotMap, int nbSlot) {
        LOG.debug("In choosetribPort: edgeList = {} ", path.getEdgeList());
        Map<String, Uint16> tribPortMap = new HashMap<>();
        for (PceGraphEdge edge : path.getEdgeList()) {
            List<Uint16> srcTpnPool =
                allPceNodes
                    .get(new NodeId(edge.link().getSourceId()))
                    .getAvailableTribPorts()
                    .get(edge.link().getSourceTP());
            List<Uint16> destTpnPool =
                allPceNodes
                    .get(new NodeId(edge.link().getDestId()))
                    .getAvailableTribPorts()
                    .get(edge.link().getDestTP());
            List<Uint16> commonEdgeTpnPool = new ArrayList<>();
            if (srcTpnPool == null || destTpnPool == null) {
                LOG.warn("Analysing Edges, did not succeed retrieving Trib port Pool for either Src {} and/or Dest {}",
                    edge.link().getSourceId(), edge.link().getDestId());
                return tribPortMap;
            }
            for (Uint16 srcTpn : srcTpnPool) {
                if (destTpnPool.contains(srcTpn)) {
                    commonEdgeTpnPool.add(srcTpn);
                }
            }
            if (commonEdgeTpnPool.isEmpty()) {
                continue;
            }
            Integer startTribSlot = tribSlotMap.values().stream().findFirst().orElseThrow().get(0).toJava();
            Integer tribPort = (int) Math.ceil((double)startTribSlot / nbSlot);
            for (Uint16 commonTribPort : commonEdgeTpnPool) {
                if (tribPort.equals(commonTribPort.toJava())) {
                    tribPortMap.put(edge.link().getLinkId(), commonTribPort);
                }
            }
        }
        tribPortMap.forEach((k,v) -> LOG.info("TribPortMap : k = {}, v = {}", k, v));
        return tribPortMap;
    }

    private Map<String, List<Uint16>> chooseTribSlot(GraphPath<String, PceGraphEdge> path,
            Map<NodeId, PceNode> allPceNodes, int nbSlot) {
        LOG.debug("In choosetribSlot: edgeList = {} ", path.getEdgeList());
        Map<String, List<Uint16>> tribSlotMap = new HashMap<>();
        for (PceGraphEdge edge : path.getEdgeList()) {
            List<Uint16> srcTsPool =
                allPceNodes
                    .get(new NodeId(edge.link().getSourceId()))
                    .getAvailableTribSlots()
                    .get(edge.link().getSourceTP());
            List<Uint16> destTsPool =
                allPceNodes
                    .get(new NodeId(edge.link().getDestId()))
                    .getAvailableTribSlots()
                    .get(edge.link().getDestTP());
            List<Uint16> commonEdgeTsPoolList = new ArrayList<>();
            if (srcTsPool == null || destTsPool == null) {
                LOG.warn("Analysing Edges, did not succeed retrieving Time Slot Pool for either Src {} and/or Dest {}",
                    edge.link().getSourceId(), edge.link().getDestId());
                return tribSlotMap;
            }
            for (Uint16 integer : srcTsPool) {
                if (destTsPool.contains(integer)) {
                    commonEdgeTsPoolList.add(integer);
                }
            }
            commonEdgeTsPoolList.sort(Comparator.naturalOrder());
            List<Uint16> commonGoodStartEdgeTsPoolList = new ArrayList<>();
            for (Uint16 startEdgeTsPool : commonEdgeTsPoolList) {
                if (Integer.valueOf(1).equals(startEdgeTsPool.toJava() % nbSlot) || nbSlot == 1) {
                    commonGoodStartEdgeTsPoolList.add(startEdgeTsPool);
                }
            }
            commonGoodStartEdgeTsPoolList.sort(Comparator.naturalOrder());
            boolean goodTsList = false;
            List<Uint16> tribSlotList = new ArrayList<>();
            for (Uint16 goodStartTsPool : commonGoodStartEdgeTsPoolList) {
                int goodStartIndex = commonEdgeTsPoolList.indexOf(Uint16.valueOf(goodStartTsPool.intValue()));
                if (!goodTsList && commonEdgeTsPoolList.size() - goodStartIndex >= nbSlot) {
                    for (int i = 0; i < nbSlot; i++) {
                        if (!commonEdgeTsPoolList.get(goodStartIndex + i)
                                .equals(Uint16.valueOf(goodStartTsPool.toJava() + i))) {
                            goodTsList = false;
                            tribSlotList.clear();
                            break;
                        }
                        tribSlotList.add(commonEdgeTsPoolList.get(goodStartIndex + i));
                        goodTsList = true;
                    }
                }
            }
            tribSlotMap.put(edge.link().getLinkId(), tribSlotList);
        }
        tribSlotMap.forEach((k,v) -> LOG.info("TribSlotMap : k = {}, v = {}", k, v));
        return tribSlotMap;
    }

    private List<OpucnTribSlotDef> getMinMaxTpTs(Map<String, Uint16> tribPort, Map<String, List<Uint16>> tribSlot) {
        if (tribPort == null || tribPort.isEmpty() || tribSlot == null || tribSlot.isEmpty()) {
            return Collections.emptyList();
        }
        String tribport = tribPort.values().toArray()[0].toString();
        @SuppressWarnings("unchecked") List<Uint16> tsList = (List<Uint16>) tribSlot.values().toArray()[0];
        return new ArrayList<>(List.of(
            OpucnTribSlotDef.getDefaultInstance(String.join(".", tribport, tsList.get(0).toString())),
            OpucnTribSlotDef.getDefaultInstance(String.join(".", tribport, tsList.get(tsList.size() - 1).toString()))));
    }

    private double checkOSNR(GraphPath<String, PceGraphEdge> path, Map<NodeId, PceNode> allPceNodes,
            Map<LinkId, PceLink> allPceLinks, String serviceType, String direction, CatalogUtils cu,
            PceGraphEdge precedingEdge, PceGraphEdge followingEdge) {
        switch (direction) {
            case StringConstants.SERVICE_DIRECTION_AZ:
                return checkOSNRaz(path, allPceNodes, allPceLinks, serviceType, cu, precedingEdge, followingEdge)
                    .getMargin().doubleValue();
            case StringConstants.SERVICE_DIRECTION_ZA:
                return checkOSNRza(path, allPceNodes, allPceLinks, serviceType, cu, precedingEdge, followingEdge)
                    .getMargin().doubleValue();
            default:
                LOG.error("PostAlgoPathValidator.CheckOSNR : unsupported direction {}", direction);
                return 0.0;
        }
    }

    /**
     * Calculates the OSNR of a path, according to the direction (AtoZ/ZtoA), using the operational-modes Catalog.
     *
     * @param path                      the AtoZ path provided by the PCE.
     * @param allPceNodes                The map of chosen/relevant PceNodes build from topology pruning.
     * @param allPceLinks               The map of PceLinks build corresponding to the whole topology.
     * @param serviceType               The service Type used to extrapolate Operational mode when it is not provided.
     * @param cu                        CatalogUtils instance.
     * @param precedingEdge             The PceGraphEdge that precedes first node of the path.
     * @param followingEdge             The PceGraphEdge that follows last node of the path.
     * @return an AToZImpairmentBuilder which includes intermediate results such as cumulated PMD/CD/PDL and OSNR to be
     *         used for cross-domain E2E service associated impairments evaluation; and the calculated margin in the
     *         case of regular path computation of an E2E service (from Xponder to XPonder).
     */
    private AToZImpairmentsBuilder checkOSNRaz(GraphPath<String, PceGraphEdge> path,
            Map<NodeId, PceNode> allPceNodes, Map<LinkId, PceLink> allPceLinks, String serviceType, CatalogUtils cu,
            PceGraphEdge precedingEdge, PceGraphEdge followingEdge) {
        Map<String, Double> signal = new HashMap<>(
            Map.of(
                "spacing", Double.valueOf(50.0),
                "calcPdl2", Double.valueOf(0),
                "calcCd", Double.valueOf(0),
                "calcPmd2", Double.valueOf(0),
                "calcOnsrLin", Double.valueOf(0.0000001),
                "pwrIn", Double.valueOf(-60.0),
                "pwrOut", Double.valueOf(-60.0)));
        double calcOnsrdB = 0;
        boolean transponderPresent = false;
        List<String> vertices = path.getVertexList();
        List<PceGraphEdge> edges = path.getEdgeList();
        // LOOP that scans the different Nodes/Links of the path and calculates
        // associated degradations
        // using CatalogUtils primitives to retrieve physical parameters and make a
        // first level calculation
        int bypassDegree = 0;
        AToZImpairmentsBuilder atozImpBldr = new AToZImpairmentsBuilder();
        String xpdrOperationalMode = "";
        for (int pathElement = 0; pathElement < 2; pathElement++) {
            bypassDegree = 0;
            PceNode currentNode = allPceNodes.get(new NodeId(vertices.get(pathElement)));
            PceNode nextNode = allPceNodes.get(new NodeId(vertices.get(pathElement + 1)));
            LOG.debug("loop of check OSNR direction AZ, Path Element = {}", pathElement);
            switch (currentNode.getORNodeType()) {
                case XPONDER:
                    LOG.debug("loop of check OSNR direction AZ: XPDR, Path Element = {}", pathElement);
                    transponderPresent = true;
                    calcXpdrOSNR(cu, signal,
                        pathElement == 0
                            // First transponder on the Path (TX side) / Last Xponder of the path (RX side)
                            ? edges.get(pathElement).link().getSourceTP()
                            : edges.get(pathElement - 1).link().getDestTP(),
                        serviceType, currentNode, nextNode, vertices.get(pathElement), pathElement,
                        pathElement == 0 ? true : false);
                    xpdrOperationalMode = getXpdrOpMode(edges.get(pathElement).link().getSourceTP(),
                        vertices.get(pathElement), pathElement, currentNode, serviceType, cu);
                    break;
                case SRG:
                    LOG.debug("loop of check OSNR direction AZ: SRG, Path Element = {}", pathElement);

                    if (edges.get(pathElement).link().getlinkType() != OpenroadmLinkType.ADDLINK) {
                        if (pathElement - 1 >= 0 && edges.get(pathElement - 1) != null
                            && edges.get(pathElement - 1).link().getlinkType() == OpenroadmLinkType.DROPLINK) {
                            // This is the case of Cross-domain interconnection where the interco is provided through a
                            // WSS-CTP NNI port but where the wavelength is immediately extracted. SRG in 2nd position
                            // Consider that PwrIn has been optimized to -10 dBm (best condition for noise mask)
                            PceLink pceLink = precedingEdge.link();
                            LOG.info("loop of check OSNR : SRG, pathElement = {} CD on preceeding link {} = {} ps",
                                pathElement, pceLink.getLinkId(), pceLink.getcd());
                            signal.put("pwrOut", Double.valueOf(-10.0) + pceLink.getspanLoss());
                            calcDropContrib(cu, signal, currentNode, pceLink);
                            double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                            //commented out to avoid spotbug DLS_DEAD_LOCAL_STORE pwrIn = impairments.get("pwrIn");
                            if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                                return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                    .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                            }
                            // After accumulated degradations are calculated, we also need to calculate
                            // resulting OSNR in dB to pass it to the method that verifies end Xponder
                            // performances are compatible with degradations experienced on the path
                            try {
                                calcOnsrdB = getOsnrDbfromOnsrLin(calcOnsr);
                                LOG.info("checkOSNR loop, last SRG osnr is {} dB", calcOnsrdB);
                                LOG.info("Loop pathElt = {}, DROP, calcOnsrdB= {}", vertices.size() - 1, calcOnsrdB);
                            } catch (ArithmeticException e) {
                                LOG.debug("In checkOSNR: OSNR is equal to 0 and the number of links is: {}",
                                    path.getEdgeList().size(), e);
                                return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                    .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                            }
                            break;
                        }
                        LOG.error("Error processing Node {} for which output link {} is not an ADDLINK Type",
                            currentNode.getNodeId(), pathElement);
                        break;
                    }
                    // This is the regular Add Case : First (optical-tunnel) or 2nd (Regular E2E service from
                    // Xponder to Xponder) node element of the path is the ADD SRG.
                    signal.put("pwrIn", Double.valueOf(0));
                    PceLink nextR2Rlink = (pathElement + 1 > edges.size() - 1)
                        ? followingEdge.link() : edges.get(pathElement + 1).link();
                    calcAddContrib(cu, signal, currentNode, nextR2Rlink);
                    LOG.debug("loop of check OSNR direction AZ: SRG, pathElement = {} link {} Pout = {}",
                        pathElement, pathElement + 1, signal.get("pwrOut"));
                    double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                    if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                        return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                            .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                    }
                    // For the ADD, degradation brought by the node are calculated from the MW-WR spec.
                    // The Degree is not considered. This means we must bypass the add-link (ADD)
                    // and the next node (Degree) which are not considered in the impairments.
                    pathElement++;
                    bypassDegree = 1;
                    break;
                case DEGREE:
                    // If path starts with degree, we are in the case of Cross-domain path computation where 2 WSS-NNI
                    // ports are interconnected through an inter-domain link
                    LOG.info("loop of check OSNR direction AZ: DEGREE, Path Element = {}", pathElement);
                    LOG.info("loop of check OSNR direction AZ: DEGREE, Path Element = {} preceedingEdge = {}",
                        pathElement, precedingEdge);
                    if (pathElement == 0 && edges.get(pathElement).link() != null
                            && edges.get(pathElement).link().getlinkType().equals(OpenroadmLinkType.DROPLINK)
                            && nextNode.getORNodeType().equals(OpenroadmNodeType.SRG)) {
                        // This is the case of Cross-domain interconnection where the interco is provided through a
                        // WSS-CTP NNI port but where the wavelength is immediately extracted.
                        // The WSS contribution is calculated on the drop link
                        break;
                    }
                    // This is the case of Cross-domain interconnection where the interco is provided through a WSS-TTP
                    // NNI port. Consider that PwrIn has been optimized to -10 dBm (best condition for noise mask)
                    signal.put("pwrOut", Double.valueOf(-10.0) + precedingEdge.link().getspanLoss());
                    LOG.info("CheckOSNRaz: call calcByPassContrib with preceeding edge = {}", precedingEdge.link());
                    calcBypassContrib(cu, signal, currentNode, nextNode,
                        precedingEdge.link(),
                        edges.get(pathElement).link());
                    double calcOnsrLin = signal.get("calcOnsrLin").doubleValue();
                    LOG.debug(
                        "Loop pathElement= {}, DEGREE, calcOnsrdB= {}", pathElement, getOsnrDbfromOnsrLin(calcOnsrLin));
                    if (calcOnsrLin == Double.NEGATIVE_INFINITY || calcOnsrLin == Double.POSITIVE_INFINITY) {
                        return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                            .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                    }
                    // increment pathElement so that in next step we will not point to Degree2 but
                    // next node
                    if (edges.get(pathElement).link().getlinkType().equals(OpenroadmLinkType.EXPRESSLINK)
                            && nextNode.getORNodeType().equals(OpenroadmNodeType.DEGREE)) {
                        // This is the case of Cross-domain interconnection where the interco is provided through a
                        // WSS-TTP NNI port : increment pathElement so that in next step we will not point to Degree2
                        // but exit loop.
                        pathElement++;
                    } else if (edges.get(pathElement).link().getlinkType().equals(OpenroadmLinkType.ROADMTOROADM)
                            && nextNode.getORNodeType().equals(OpenroadmNodeType.DEGREE)) {
                        // This is the case of Cross-domain interconnection where the interco is provided through a
                        // WSS-CTP NNI port : increment pathElement so that in next step we will not point to Degree2
                        // but exit loop. Also need to set bypassDegree to -1 so that in next loop we point to the first
                        // regular degree
                        pathElement++;
                        bypassDegree = -1;
                    }
                    LOG.info("Accumulated degradations in the path including ROADM {} + {} are CD: {}; PMD2: "
                        + "{}; Pdl2 : {}; ONSRdB : {}", currentNode.getNodeId(), nextNode.getNodeId(),
                        signal.get("calcCd"), signal.get("calcPmd2"), signal.get("calcPdl2"),
                        getOsnrDbfromOnsrLin(calcOnsrLin));
                    break;
                default:
                    LOG.error("PostAlgoPathValidator.CheckOSNR : unsupported resource type in the path chain");
            }
        }
        if (vertices.size() - 1 > 2 + bypassDegree) {
            for (int pathElement = 2 + bypassDegree; pathElement < vertices.size() - 1; pathElement++) {
                PceNode currentNode = allPceNodes.get(new NodeId(vertices.get(pathElement)));
                PceNode nextNode = allPceNodes.get(new NodeId(vertices.get(pathElement + 1)));
                LOG.debug("loop of check OSNR direction AZ: Path Element = {}", pathElement);
                switch (currentNode.getORNodeType()) {
                    case SRG:
                        LOG.debug("loop of check OSNR direction AZ: SRG, Path Element = {}", pathElement);
                        // Other case is DROP, for which cnt is unchanged (.DROP)
                        if (edges.get(pathElement - 1).link().getlinkType() != OpenroadmLinkType.DROPLINK) {
                            LOG.error("Error processing Node {} for which input link {} is not a DROPLINK Type",
                                currentNode.getNodeId(), pathElement - 1);
                        }
                        PceLink pceLink = edges.get(pathElement - 2).link();
                        LOG.info("loop of check OSNR : SRG, pathElement = {} CD on preceeding link {} = {} ps",
                            pathElement, pathElement - 2, pceLink.getcd());
                        calcDropContrib(cu, signal, currentNode, pceLink);
                        double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                        if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                            return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                        }
                        // If SRG is not the first or the second element of the Path, it is the DROP
                        // side.
                        // After accumulated degradations are calculated, we also need to calculate
                        // resulting OSNR in dB to pass it to the method that verifies end Xponder
                        // performances are compatible with degradations experienced on the path
                        try {
                            calcOnsrdB = getOsnrDbfromOnsrLin(calcOnsr);
                            LOG.info("checkOSNR loop, last SRG osnr is {} dB", calcOnsrdB);
                            LOG.info("Loop pathElement = {}, DROP, calcOnsrdB= {}", pathElement, calcOnsrdB);
                        } catch (ArithmeticException e) {
                            LOG.debug("In checkOSNR: OSNR is equal to 0 and the number of links is: {}",
                                path.getEdgeList().size(), e);
                            return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                        }
                        break;
                    case DEGREE:
                        if (nextNode.getORNodeType() != OpenroadmNodeType.DEGREE) {
                            //This is the case of DROP, ROADM degree is not considered
                            break;
                        }
                        LOG.info("loop of check OSNR direction AZ: DEGREE, Path Element = {}", pathElement);
                        calcBypassContrib(cu, signal, currentNode, nextNode,
                            edges.get(pathElement - 1).link(),
                            pathElement + 1 <= edges.size() - 1
                                ? edges.get(pathElement + 1).link()
                                : followingEdge.link()
                        );
                        double calcOnsrLin = signal.get("calcOnsrLin").doubleValue();
                        LOG.debug("Loop pathElement= {}, DEGREE, calcOnsrdB= {}",
                            pathElement, getOsnrDbfromOnsrLin(calcOnsrLin));
                        if (calcOnsrLin == Double.NEGATIVE_INFINITY || calcOnsrLin == Double.POSITIVE_INFINITY) {
                            return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                        }
                        // increment pathElement so that in next step we will not point to Degree2 but
                        // next node
                        pathElement++;
                        LOG.info("Accumulated degradations in the path including ROADM {} + {} are CD: {}; PMD2: "
                            + "{}; Pdl2 : {}; ONSRdB : {}", currentNode.getNodeId(), nextNode.getNodeId(),
                            signal.get("calcCd"), signal.get("calcPmd2"), signal.get("calcPdl2"),
                            getOsnrDbfromOnsrLin(calcOnsrLin));
                        break;
                    case XPONDER:
                        LOG.debug("loop of check OSNR direction AZ: XPDR, Path Element = {}", pathElement);
                        LOG.error("unsupported back to back transponder configuration");
                        return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                            .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                    default:
                        LOG.error("PostAlgoPathValidator.CheckOSNR : unsupported resource type in the path chain");
                }
            }
        }

        double margin = 0;
        double rxosnr = 0.0;
        PceNode currentNode = allPceNodes.get(new NodeId(vertices.get(vertices.size() - 1)));
        LOG.debug("loop of check OSNR, Path Element = {}", vertices.size() - 1);
        switch (currentNode.getORNodeType()) {
            case XPONDER:
                LOG.debug("loop of check OSNR direction AZ: XPDR, Path Element = {}", vertices.size() - 1);
                transponderPresent = true;
                // TSP is the last of the path
                margin = getLastXpdrMargin(cu, signal, edges.get(vertices.size() - 2).link().getDestTP(),
                    serviceType, currentNode, vertices.get(vertices.size() - 1), vertices.size() - 1);
                rxosnr = getXpdrRxOsnr(cu, edges.get(vertices.size() - 2).link().getDestTP(),
                    serviceType, currentNode, vertices.get(vertices.size() - 1), vertices.size() - 1);
                xpdrOperationalMode = getXpdrOpMode(edges.get(vertices.size() - 2).link().getDestTP(),
                    vertices.get(vertices.size() - 1), vertices.size() - 1, currentNode, serviceType, cu);
                break;
            case SRG:
                LOG.debug("loop of check OSNR direction AZ: SRG, Path Element = {}", vertices.size() - 1);
                // Other case is DROP, for which cnt is unchanged (.DROP)
                if (edges.get(vertices.size() - 2).link().getlinkType() != OpenroadmLinkType.DROPLINK) {
                    LOG.error("Error processing Node {} for which input link {} is not a DROPLINK Type",
                        currentNode.getNodeId(), vertices.size() - 2);
                }
                PceLink pceLink = edges.get(vertices.size() - 3).link();
                LOG.info("loop of check OSNR : SRG, pathElement = {} CD on preceeding link {} = {} ps",
                    vertices.size() - 1, vertices.size() - 3, pceLink.getcd());
                calcDropContrib(cu, signal, currentNode, pceLink);
                double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                //commented out to avoid spotbug DLS_DEAD_LOCAL_STORE pwrIn = impairments.get("pwrIn");
                if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                    return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                        .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                }
                // If SRG is not the first or the second element of the Path, it is the DROP
                // side.
                // After accumulated degradations are calculated, we also need to calculate
                // resulting OSNR in dB to pass it to the method that verifies end Xponder
                // performances are compatible with degradations experienced on the path
                try {
                    calcOnsrdB = getOsnrDbfromOnsrLin(calcOnsr);
                    LOG.info("checkOSNR loop, last SRG osnr is {} dB", calcOnsrdB);
                    LOG.info("Loop pathElement = {}, DROP, calcOnsrdB= {}", vertices.size() - 1, calcOnsrdB);
                } catch (ArithmeticException e) {
                    LOG.debug("In checkOSNR: OSNR is equal to 0 and the number of links is: {}",
                        path.getEdgeList().size(), e);
                    return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                        .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                }
                break;
            case DEGREE:
                // If path ends with degree, we are in the case of Cross-domain path computation where 2 WSS-NNI
                // ports are interconnected through an inter-domain link
                // If the interconnection is done through a line port, the degradation associated with the 2 last
                // degrees has been accounted in previous loop. There is nothing more to do.
                if (edges.get(vertices.size() - 2).link().getlinkType() == OpenroadmLinkType.EXPRESSLINK
                        || edges.get(vertices.size() - 2).link().getlinkType() == OpenroadmLinkType.ADDLINK) {
                    break;
                }
                // If the interconnection is done through a WSS-CTP-NNI port we need to account for degradation
                //  according to the WSS EXPRESS RX Specification.

                LOG.info("loop of check OSNR direction AZ: DEGREE, Path Element = {}", vertices.size() - 1);
                // TODO: Will need to update to specific Bypass contrib calculation based on WSS-NNI specification
                // (in construction in OR MSA)
                calcBypassContrib(cu, signal, currentNode, null, edges.get(vertices.size() - 2).link(),
                    followingEdge.link());
                double calcOnsrLin = signal.get("calcOnsrLin").doubleValue();
                if (calcOnsrLin == Double.NEGATIVE_INFINITY || calcOnsrLin == Double.POSITIVE_INFINITY) {
                    return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                        .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                } else {
                    try {
                        calcOnsrdB = getOsnrDbfromOnsrLin(calcOnsrLin);
                    } catch (ArithmeticException e) {
                        LOG.debug("In checkOSNR: OSNR is equal to 0 and the number of links is: {}",
                            path.getEdgeList().size(), e);
                    }
                }
                break;
            default:
                LOG.error("PostAlgoPathValidator.CheckOSNR : unsupported resource type in the path chain last element");
        }
        LOG.info("CheckOSNRaz: accumulated CD = {} ps, PMD = {} ps, PDL = {} dB, and resulting OSNR calcOnsrdB = {} "
            + "dB and ONSR dB extrapolated from calcosnrlin = {} including non linear contributions",
            signal.get("calcCd"), Math.sqrt(signal.get("calcPmd2").doubleValue()),
            Math.sqrt(signal.get("calcPdl2").doubleValue()), calcOnsrdB,
            getOsnrDbfromOnsrLin(signal.get("calcOnsrLin").doubleValue()));

        if (!Double.isFinite(margin)) {
            LOG.error("calculated margin {} is not a finite value, path is rejected", margin);
            return atozImpBldr.setMargin(Decimal64.valueOf(BigDecimal.valueOf(-1.0).setScale(3, RoundingMode.HALF_EVEN))
                    .scaleTo(3));
        }
        atozImpBldr
            .setXponderOperationalMode(xpdrOperationalMode)
            .setAccumulatedCd(Decimal64.valueOf(new BigDecimal(signal.get("calcCd"))
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3))
            .setAccumulatedPmd2(Decimal64.valueOf(new BigDecimal(signal.get("calcPmd2"))
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3))
            .setAccumulatedPdl2(Decimal64.valueOf(new BigDecimal(signal.get("calcPdl2"))
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3))
            .setTargetRxOsnr(new RatioDB(Decimal64.valueOf(new BigDecimal(rxosnr).setScale(3, RoundingMode.HALF_EVEN))
                .scaleTo(3)))
            .setOsnrContribution(new RatioDB(Decimal64.valueOf(new BigDecimal(
                getOsnrDbfromOnsrLin(signal.get("calcOnsrLin").doubleValue())).setScale(3, RoundingMode.HALF_EVEN))
                .scaleTo(3)))
            .setMargin(Decimal64.valueOf(new BigDecimal(margin).setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
        LOG.info("Building AtoZImpairmentBuilder {}", atozImpBldr);

        if (!transponderPresent || precedingEdge != null || followingEdge != null) {
            LOG.info("At least one end not equiped with transponder, User shall check from CD, PMD, and OSNR values"
                + "  provided that optical tunnel degradations are compatible with external transponder performances");
            return atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(0.0)
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
        }
        double delta = margin - SYS_MARGIN;
        LOG.info("CheckOSNRaz: Transponder Operational mode results in a residual margin of {} dB, according "
            + "to CD, PMD and DGD induced penalties and set System Margin of {} dB.",
            delta, SYS_MARGIN);
        String validationMessage = delta >= 0 ? "VALIDATED" : "INVALIDATED";
        LOG.info("- In checkOSNR: A to Z Path from {} to {} {}",
                vertices.get(0), vertices.get(vertices.size() - 1), validationMessage);

        atozImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(delta).setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
        atozImpBldr.setXponderOperationalMode(xpdrOperationalMode);

        return atozImpBldr;
    }

    /**
     * Calculates the OSNR of a path, according to the direction (AtoZ/ZtoA), using the operational-modes Catalog.
     *
     * @param path                      the AtoZ path provided by the PCE.
     * @param allPceNodes               The map of chosen/relevant PceNodes build from topology pruning.
     * @param allPceLinks               The map of PceLinks build corresponding to the whole topology.
     * @param serviceType               The service Type used to extrapolate Operational mode when it is not provided.
     * @param cu                        CatalogUtils instance.
     * @param precedingEdge             The PceGraphEdge that precedes first node of the path.
     * @param followingEdge             The PceGraphEdge that follows last node of the path.
     * @return an ZToAImpairmentBuilder which includes intermediate results such as cumulated PMD/CD/PDL and OSNR to be
     *         used for cross-domain E2E service associated impairments evaluation; and the calculated margin in the
     *         case of regular path computation of an E2E service (from Xponder to XPonder).
     */
    private ZToAImpairmentsBuilder checkOSNRza(GraphPath<String, PceGraphEdge> path,
            Map<NodeId, PceNode> allPceNodes, Map<LinkId, PceLink> allPceLinks, String serviceType, CatalogUtils cu,
            PceGraphEdge precedingEdge, PceGraphEdge followingEdge) {
        Map<String, Double> signal = new HashMap<>(
            Map.of(
                "spacing", Double.valueOf(50.0),
                "calcPdl2", Double.valueOf(0),
                "calcCd", Double.valueOf(0),
                "calcPmd2", Double.valueOf(0),
                "calcOnsrLin", Double.valueOf(0.0000001),
                "pwrIn", Double.valueOf(-60.0),
                "pwrOut", Double.valueOf(-60.0)));
        double calcOnsrdB = 0;
        boolean transponderPresent = false;
        List<String> vertices = path.getVertexList();
        List<PceGraphEdge> edges = path.getEdgeList();
        // LOOP that scans the different Nodes/Links of the path and calculates
        // associated degradations
        // using CatalogUtils primitives to retrieve physical parameters and make a
        // first level calculation
        String xpdrOperationalMode = "";
        int bypassDegree = 0;
        ZToAImpairmentsBuilder ztoaImpBldr = new ZToAImpairmentsBuilder();
        for (int pathElement = vertices.size() - 1; pathElement > vertices.size() - 3; pathElement--) {
            bypassDegree = 0;
            PceNode currentNode = allPceNodes.get(new NodeId(vertices.get(pathElement)));
            PceNode nextNode = allPceNodes.get(new NodeId(vertices.get(pathElement - 1)));
            LOG.info("loop of check OSNR direction ZA:  Path Element = {}", pathElement);
            PceLink pceLink = null;
            switch (currentNode.getORNodeType()) {
                case XPONDER:
                    LOG.debug("loop of check OSNR direction ZA: XPDR, Path Element = {}", pathElement);
                    transponderPresent = true;
                    calcXpdrOSNR(cu, signal,
                        pathElement == vertices.size() - 1
                            // First transponder on the Path (TX side) / Last Xponder of the path (RX side)
                            ? getOppPceLink(pathElement - 1, edges, allPceLinks).getSourceTP()
                            : getOppPceLink((pathElement), edges, allPceLinks).getDestTP(),
                        serviceType, currentNode, nextNode, vertices.get(pathElement), pathElement,
                        pathElement == vertices.size() - 1 ? false : true);
                    xpdrOperationalMode = getXpdrOpMode(getOppPceLink(pathElement - 1, edges, allPceLinks)
                        .getSourceTP(), vertices.get(pathElement), pathElement, currentNode, serviceType, cu);
                    break;
                case SRG:
                    LOG.info("loop of check OSNR direction ZA: SRG, Path Element = {}", pathElement);
                    if (getOppPceLink(pathElement - 1, edges, allPceLinks).getlinkType() != OpenroadmLinkType.ADDLINK) {
                        if (pathElement >= 1
                                && edges.get(pathElement - 1) != null
                                && edges.get(pathElement - 1).link().getlinkType() == OpenroadmLinkType.ADDLINK) {
                            // This is the case of Cross-domain interconnection where the interco is provided through a
                            // WSS-CTP NNI port but where the wavelength is immediately extracted. SRG in 2nd position
                            LOG.info("loop of check OSNR : SRG, pathElement = {} Found Drop Link", pathElement);
                            pceLink = getOppositePceLink(precedingEdge.link(), allPceLinks);
                            LOG.info("loop of check OSNR : SRG, pathElement = {} CD on followding link {} = {} ps",
                                pathElement, pceLink.getLinkId(), pceLink.getcd());
                            signal.put("pwrOut", Double.valueOf(-10.0) + pceLink.getspanLoss());
                            LOG.info("loop of check OSNR : SRG, pathElement = {} Drop Link is {}", pathElement,
                                pceLink.getLinkId());
                            calcDropContrib(cu, signal, currentNode, pceLink);
                            double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                            //commented out to avoid spotbug DLS_DEAD_LOCAL_STORE pwrIn = impairments.get("pwrIn");
                            if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                                return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                    .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                            }
                            break;
                        } else if (edges.get(pathElement) != null
                                && edges.get(pathElement).link().getlinkType() == OpenroadmLinkType.ADDLINK) {
                            // This is the case of Cross-domain interconnection where the interco is provided through a
                            // WSS-TTP NNI port but where the wavelength is extracted. SRG in 2nd position
                            LOG.info("loop of check OSNR : SRG, pathElement = {} Found Drop Link", pathElement);
                            pceLink = getOppositePceLink(followingEdge.link(), allPceLinks);
                            LOG.info("loop of check OSNR : SRG, pathElement = {} CD on followding link {} = {} ps",
                                pathElement, pceLink.getLinkId(), pceLink.getcd());
                            signal.put("pwrOut", Double.valueOf(-10.0) + pceLink.getspanLoss());
                            LOG.info("loop of check OSNR : SRG, pathElement = {} Drop Link is {}", pathElement,
                                pceLink.getLinkId());
                            calcDropContrib(cu, signal, currentNode, pceLink);
                            double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                            //commented out to avoid spotbug DLS_DEAD_LOCAL_STORE pwrIn = impairments.get("pwrIn");
                            if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                                return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                    .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                            }
                            break;
                        }
                        LOG.error("Error processing Node {} for which output link {} is not an ADDLINK Type",
                            currentNode.getNodeId(), pathElement - 1);
                        break;
                    }
                    // This is ADD case : First (optical-tunnel) or 2nd (Regular E2E service from
                    // Xponder to Xponder) node element of the path is the ADD SRG.
                    signal.put("pwrIn", Double.valueOf(0));
                    pceLink = pathElement > 1
                        ? getOppPceLink(pathElement - 2, edges, allPceLinks)
                        : getOppositePceLink(precedingEdge.link(), allPceLinks);
                    calcAddContrib(cu, signal, currentNode, pceLink);
                    double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                    if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                        return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                            .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                    }
                    // For the ADD, degradation brought by the node are calculated from the MW-WR spec.
                    // The Degree is not considered. This means we must bypass the add-link (ADD)
                    // and the next node (Degree) which are not considered in the impairments.
                    pathElement--;
                    bypassDegree = 1;
                    break;
                case DEGREE:
                    // If path starts with degree, we are in the case of Cross-domain path computation where 2 WSS-NNI
                    // ports are interconnected through an inter-domain link
                    LOG.info("loop of check OSNR direction ZA: DEGREE, Path Element = {}", pathElement);
                    if ((pathElement == vertices.size() - 1) && edges.get(pathElement - 1).link() != null
                            && edges.get(pathElement - 1).link().getlinkType().equals(OpenroadmLinkType.ADDLINK)
                            && nextNode.getORNodeType().equals(OpenroadmNodeType.SRG)) {
                        // This is the case of Cross-domain interconnection where the interco is provided through a
                        // WSS-CTP NNI port but where the wavelength is immediately extracted.
                        // The WSS contribution is calculated on the drop link
                        break;
                    }
                    LOG.info("loop of check OSNR direction ZA: DEGREE, Path Element = {}", pathElement);
                    LOG.info("loop of check OSNR direction ZA: DEGREE, Path Element = {} followingEdge = {}",
                        pathElement, followingEdge);
                    if (edges.get(pathElement - 1).link().getlinkType().equals(OpenroadmLinkType.EXPRESSLINK)
                            && nextNode.getORNodeType().equals(OpenroadmNodeType.DEGREE)) {
                        // Consider that PwrIn has been optimized to -10 dBm (best condition for noise mask)
                        LOG.info("loop of check OSNR direction ZA: callBypassContrib with currentnode = {}"
                            + "nextNode = {}", currentNode, nextNode);
                        LOG.info("loop of check OSNR direction ZA: callBypassContrib with pceLink1 = {}",
                            getOppPceLink(pathElement - 1, edges, allPceLinks));
                        LOG.info("loop of check OSNR direction ZA: callBypassContrib with directpceLink0 = {} ",
                            followingEdge.link());
                        LOG.info("loop of check OSNR direction ZA: callBypassContrib with pceLink0.oppositeLinkId= {} ",
                            followingEdge.link().getOppositeLinkId());
                        LOG.info("loop of check OSNR  ZA: callBypassContrib with UUID(pceLink0.oppositeLinkId)= {} ",
                            new Uuid(UUID.nameUUIDFromBytes(followingEdge.link().getOppositeLinkId()
                                .getBytes(StandardCharsets.UTF_8)).toString()));
                        LOG.info("loop of check OSNR direction ZA: callBypassContrib with oppositepceLink0 = {} ",
                            getOppositePceLink(followingEdge.link(), allPceLinks));
                        pceLink = getOppositePceLink(followingEdge.link(), allPceLinks);
                        signal.put("pwrOut", Double.valueOf(-10.0) + pceLink.getspanLoss());
                        calcBypassContrib(cu, signal, currentNode, nextNode,
                            getOppositePceLink(followingEdge.link(), allPceLinks),
                            getOppPceLink(pathElement - 1, edges, allPceLinks));
                        double calcOnsrLin = signal.get("calcOnsrLin").doubleValue();
                        LOG.info("Loop pathElement= {}, DEGREE, calcOnsrdB= {}",
                            pathElement, getOsnrDbfromOnsrLin(calcOnsrLin));
                        if (calcOnsrLin == Double.NEGATIVE_INFINITY || calcOnsrLin == Double.POSITIVE_INFINITY) {
                            return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                        }
                        LOG.info("Accumulated degradations in the path including ROADM {} + {} are CD: {}; PMD2: "
                            + "{}; Pdl2 : {}; ONSRdB : {}", currentNode.getNodeId(), nextNode.getNodeId(),
                            signal.get("calcCd"), signal.get("calcPmd2"), signal.get("calcPdl2"),
                            getOsnrDbfromOnsrLin(calcOnsrLin));
                        // This is the case of Cross-domain interconnection where the interco is provided through a
                        // WSS-TTP NNI port : decrement pathElement so that in next step we will not point to Degree2
                        //  but exit loop.
                        pathElement--;
                    } else if (edges.get(pathElement - 1).link().getlinkType().equals(OpenroadmLinkType.ROADMTOROADM)
                            && nextNode.getORNodeType().equals(OpenroadmNodeType.DEGREE)) {
                        // This is the case of Cross-domain interconnection where the interco is provided through a
                        // WSS-CTP NNI port : The Express contribution has been accounted on precedent subpath.
                        // decrement pathElement so that in next step we will not point to Degree2
                        // but exit loop. Also need to set bypassDegree to -1 so that in next loop we point to the first
                        // regular degree
                        pathElement--;
                        bypassDegree = -1;
                    }
                    break;
                default:
                    LOG.error("PostAlgoPathValidator.CheckOSNR : unsupported resource type in the path chain");
            }
        }
        if (vertices.size() - 3 - bypassDegree > 1) {
            for (int pathElement = vertices.size() - 3 - bypassDegree; pathElement > 0; pathElement--) {
                PceNode currentNode = allPceNodes.get(new NodeId(vertices.get(pathElement)));
                PceNode nextNode = allPceNodes.get(new NodeId(vertices.get(pathElement - 1)));
                LOG.debug("loop of check OSNR direction ZA: Path Element = {}", pathElement);
                switch (currentNode.getORNodeType()) {
                    case SRG:
                        LOG.debug("loop of check OSNR direction ZA: SRG, Path Element = {}", pathElement);
                        if (getOppPceLink(pathElement, edges, allPceLinks).getlinkType()
                                != OpenroadmLinkType.DROPLINK) {
                            LOG.error("Error processing Node {} for which input link {} is not a DROPLINK Type",
                                currentNode.getNodeId(), pathElement);
                        }
                        PceLink pceLink = getOppPceLink(pathElement + 1, edges, allPceLinks);
                        LOG.info("loop of check OSNR direction ZA: SRG, path Element = {} CD on preceeding link {} "
                            + "= {} ps", pathElement, pathElement + 1, pceLink.getcd());
                        calcDropContrib(cu, signal, currentNode, pceLink);
                        double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                        if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                            return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                        }
                        // If SRG is not the first or the second element of the Path, it is the DROP
                        // side.
                        // After accumulated degradations are calculated, we also need to calculate
                        // resulting OSNR in dB to pass it to the method that verifies end Xponder
                        // performances are compatible with degradations experienced on the path
                        try {
                            calcOnsrdB = getOsnrDbfromOnsrLin(calcOnsr);
                            LOG.info("checkOSNR loop, last SRG osnr is {} dB", calcOnsrdB);
                            LOG.info("Loop Path Element = {}, DROP, calcOnsrdB= {}", pathElement, calcOnsrdB);
                        } catch (ArithmeticException e) {
                            LOG.debug("In checkOSNR: OSNR is equal to 0 and the number of links is: {}",
                                path.getEdgeList().size(), e);
                            return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                        }
                        break;
                    case DEGREE:
                        if (nextNode.getORNodeType() != OpenroadmNodeType.DEGREE) {
                            //This is the case of DROP, ROADM degree is not considered
                            break;
                        }
                        LOG.info("loop of check OSNR direction ZA: DEGREE, Path Element = {}", pathElement);
                        calcBypassContrib(cu, signal, currentNode, nextNode,
                            getOppPceLink(pathElement, edges, allPceLinks),
                            pathElement - 2 >= 0
                                ? getOppPceLink(pathElement - 2, edges, allPceLinks)
                                : getOppositePceLink(precedingEdge.link(), allPceLinks)
                        );
                        double calcOnsrLin = signal.get("calcOnsrLin").doubleValue();
                        LOG.debug("Loop Path Element = {}, DEGREE, calcOnsrdB= {}",
                                pathElement, getOsnrDbfromOnsrLin(calcOnsrLin));
                        if (calcOnsrLin == Double.NEGATIVE_INFINITY || calcOnsrLin == Double.POSITIVE_INFINITY) {
                            return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                        }
                        // decrement pathElement so that in next step we will not point to Degree2 but
                        // next node
                        pathElement--;
                        LOG.info("Accumulated degradations in the path including ROADM {} + {} are CD: {}; PMD2: "
                            + "{}; Pdl2 : {}; ONSRdB : {}", currentNode.getNodeId(), nextNode.getNodeId(),
                            signal.get("calcCd"), signal.get("calcPmd2"), signal.get("calcPdl2"),
                            getOsnrDbfromOnsrLin(calcOnsrLin));
                        break;
                    case XPONDER:
                        LOG.debug("loop of check OSNR direction AZ: XPDR, Path Element = {}", pathElement);
                        LOG.error("unsupported back to back transponder configuration");
                        return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                            .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                    default:
                        LOG.error("PostAlgoPathValidator.CheckOSNR : unsupported resource type in the path chain");
                }
            }
        }

        double margin = 0;
        double rxosnr = 0.0;
        PceNode currentNode = allPceNodes.get(new NodeId(vertices.get(0)));
        LOG.debug("loop of check OSNR direction ZA: Path Element = 0");
        switch (currentNode.getORNodeType()) {
            case XPONDER:
                LOG.debug("loop of check OSNR direction ZA: XPDR, Path Element = 0");
                transponderPresent = true;
                // TSP is the last of the path
                margin = getLastXpdrMargin(cu, signal, getOppPceLink(0, edges, allPceLinks).getDestTP(),
                    serviceType, currentNode, vertices.get(0), 0);
                rxosnr = getXpdrRxOsnr(cu, getOppPceLink(0, edges, allPceLinks).getDestTP(),
                    serviceType, currentNode, vertices.get(0), 0);
                xpdrOperationalMode = getXpdrOpMode(getOppPceLink(0, edges, allPceLinks).getDestTP(),
                    vertices.get(0), 0, currentNode, serviceType, cu);
                break;
            case SRG:
                LOG.debug("loop of check OSNR direction ZA: SRG, Path Element = 0");
                if (getOppPceLink(0, edges, allPceLinks).getlinkType() != OpenroadmLinkType.DROPLINK) {
                    LOG.error("Error processing Node {} for which input link 0 is not a DROPLINK Type",
                        currentNode.getNodeId());
                }
                PceLink pceLink = getOppPceLink(1, edges, allPceLinks);
                LOG.info("loop of check OSNR direction ZA: SRG, path Element = 0 CD on preceeding link 1 = {} ps",
                    pceLink.getcd());
                calcDropContrib(cu, signal, currentNode, pceLink);
                double calcOnsr = signal.get("calcOnsrLin").doubleValue();
                //commented out to avoid spotbug DLS_DEAD_LOCAL_STORE pwrIn = impairments.get("pwrIn");
                if (calcOnsr == Double.NEGATIVE_INFINITY || calcOnsr == Double.POSITIVE_INFINITY) {
                    return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                        .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                }
                // If SRG is not the first or the second element of the Path, it is the DROP
                // side.
                // After accumulated degradations are calculated, we also need to calculate
                // resulting OSNR in dB to pass it to the method that verifies end Xponder
                // performances are compatible with degradations experienced on the path
                try {
                    calcOnsrdB = getOsnrDbfromOnsrLin(calcOnsr);
                    LOG.info("checkOSNR loop, last SRG osnr is {} dB", calcOnsrdB);
                    LOG.info("Loop Path Element = 0, DROP, calcOnsrdB= {}", calcOnsrdB);
                } catch (ArithmeticException e) {
                    LOG.debug("In checkOSNR: OSNR is equal to 0 and the number of links is: {}",
                        path.getEdgeList().size(), e);
                    return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                        .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                }
                break;
            case DEGREE:
                // If path ends with degree, we are in the case of Cross-domain path computation where 2 WSS-NNI
                // ports are interconnected through an inter-domain link
                // If the interconnection is done through a line port, the degradation associated with the 2 last
                // degrees has been accounted in previous loop. There is nothing more to do.
                // If the interconnection is done through a WSS-CTP-NNI port we need to account for degradation
                //  according to the WSS EXPRESS RX Specification.
                if (edges.get(0).link().getlinkType() == OpenroadmLinkType.EXPRESSLINK
                        || edges.get(0).link().getlinkType() == OpenroadmLinkType.ADDLINK) {
                    break;
                }
                LOG.info("loop of check OSNR direction AZ: DEGREE, Path Element = {}", 0);
                // TODO: Will need to update to specific Bypass contrib calculation based on WSS-NNI specification
                // (in construction in OR MSA)
                calcBypassContrib(cu, signal, currentNode, null, edges.get(0).link(),
                    getOppositePceLink(precedingEdge.link(), allPceLinks));
                double calcOnsrLin = signal.get("calcOnsrLin").doubleValue();
                LOG.debug("Loop pathElement= {}, DEGREE, calcOnsrdB= {}", 0,
                    getOsnrDbfromOnsrLin(calcOnsrLin));
                if (calcOnsrLin == Double.NEGATIVE_INFINITY || calcOnsrLin == Double.POSITIVE_INFINITY) {
                    return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(-1.0)
                        .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
                }
                break;
            default:
                LOG.error("PostAlgoPathValidator.CheckOSNR : unsupported resource type in the path chain last element");
        }
        LOG.info("-CheckOSNRza: accumulated CD = {} ps, PMD = {} ps, PDL = {} dB, and resulting OSNR calcOnsrdB = {} "
            + "dB and ONSR dB extrapolated from calcosnrlin = {} including non linear contributions",
            signal.get("calcCd"), Math.sqrt(signal.get("calcPmd2").doubleValue()),
            Math.sqrt(signal.get("calcPdl2").doubleValue()), calcOnsrdB,
            getOsnrDbfromOnsrLin(signal.get("calcOnsrLin").doubleValue()));

        if (!Double.isFinite(margin)) {
            LOG.error("calculated margin {} is not a finite value, path is rejected", margin);
            return ztoaImpBldr.setMargin(Decimal64.valueOf(BigDecimal.valueOf(-1.0).setScale(3, RoundingMode.HALF_EVEN))
                    .scaleTo(3));
        }
        ztoaImpBldr
            .setXponderOperationalMode(xpdrOperationalMode)
            .setAccumulatedCd(Decimal64.valueOf(new BigDecimal(signal.get("calcCd"))
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3))
            .setAccumulatedPmd2(Decimal64.valueOf(new BigDecimal(signal.get("calcPmd2"))
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3))
            .setAccumulatedPdl2(Decimal64.valueOf(new BigDecimal(signal.get("calcPdl2"))
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3))
            .setTargetRxOsnr(new RatioDB(Decimal64.valueOf(new BigDecimal(rxosnr).setScale(3, RoundingMode.HALF_EVEN))
                .scaleTo(3)))
            .setOsnrContribution(new RatioDB(Decimal64.valueOf(new BigDecimal(
                getOsnrDbfromOnsrLin(signal.get("calcOnsrLin").doubleValue())).setScale(3, RoundingMode.HALF_EVEN))
                .scaleTo(3)))
            .setMargin(Decimal64.valueOf(new BigDecimal(margin).setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
        LOG.info("Building ZtoAImpairmentBuilder {}", ztoaImpBldr);

        if (!transponderPresent || precedingEdge != null || followingEdge != null) {
            LOG.info("At least one end not equiped with transponder, User shall check from CD, PMD, and OSNR values"
                + " provided that optical tunnel degradations are compatible with external transponder performances");
            return ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(0.0)
                .setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
        }
        double delta = margin - SYS_MARGIN;
        LOG.info("In checkOSNR: Transponder Operational mode results in a residual margin of {} dB, according "
            + "to CD, PMD and DGD induced penalties and set System Margin of {} dB.",
            delta, SYS_MARGIN);
        String validationMessage = delta >= 0 ? "VALIDATED" : "INVALIDATED";
        LOG.info("- In checkOSNR: Z to A Path from {} to {} {}",
                vertices.get(vertices.size() - 1), vertices.get(0), validationMessage);

        ztoaImpBldr.setMargin(Decimal64.valueOf(new BigDecimal(delta).setScale(3, RoundingMode.HALF_EVEN)).scaleTo(3));
        ztoaImpBldr.setXponderOperationalMode(xpdrOperationalMode);

        return ztoaImpBldr;
    }

    private String setOpMode(String opMode, String defaultMode) {
        return
            opMode == null || opMode.isEmpty() || opMode.contentEquals(StringConstants.UNKNOWN_MODE)
                ? defaultMode
                : opMode;
    }

    private PceLink getOppPceLink(Integer pathEltNber, List<PceGraphEdge> edges,
            Map<LinkId, PceLink> allPceLinks) {
        return allPceLinks.get(new LinkId(edges.get(pathEltNber).link().getOppositeLinkId()));
    }

    private PceLink getOppositePceLink(PceLink link, Map<LinkId, PceLink> allPceLinks) {
        PceLink oppLink = allPceLinks.get(new LinkId(link.getOppositeLinkId()));
        // In the case of 2nd step of cross-domain path computation, followingEdge and preceding Edge are computed from
        // the OR topology where linkId correspond to names. But in the 2nd step, AllPceLink owns links from tapi domain
        // where link ID are the UUID computed from the names. Thus, if we don't find the Id as the key, we try with the
        // UUID computed from the name that corresponds to the linkId of the interdomain link in the TAPI domain.
        if (oppLink == null) {
            oppLink = allPceLinks.get(new LinkId(
                UUID.nameUUIDFromBytes(link.getOppositeLinkId().getBytes(StandardCharsets.UTF_8)).toString()));
        }
        return oppLink;
    }

    private String getXpdrOpMode(String nwTpId, String vertice, int pathElement, PceNode currentNode,
            String serviceType, CatalogUtils cu) {
        // First case : OpenROADM topology . Try to retrieve Operational mode from XpdrNetworkAttributres
        DataObjectIdentifier<TerminationPoint1> nwTpIid =
                InstanceIdentifiers.createNetworkTerminationPoint1IIDBuilder(vertice, nwTpId);
        String opMode = cu.getPceOperationalModeFromServiceType(CatalogConstant.CatalogNodeType.TSP, serviceType);
        try {
            if (networkTransactionService.read(LogicalDatastoreType.CONFIGURATION, nwTpIid).get().isPresent()) {
                // If the operational mode of the Xponder is not consistent nor declared in the topology (Network TP)
                opMode = setOpMode(
                    currentNode.getXponderOperationalMode(
                        networkTransactionService
                                .read(LogicalDatastoreType.CONFIGURATION, nwTpIid)
                                .get().orElseThrow().getXpdrNetworkAttributes()),
                    // Operational mode is found as an attribute of the network TP
                    opMode);
                    // Operational mode is retrieved from the service Type assuming it is supported
                    // by the Xponder
                LOG.info(
                    "Transponder {} corresponding to path Element {} in the path has {} operational mode",
                    currentNode.getNodeId().getValue(), pathElement, opMode);
                return opMode;
            }
        } catch (InterruptedException | ExecutionException e1) {
            if (e1 instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            LOG.debug("Issue accessing the XponderNetworkAttributes of {} for Transponder {}"
                + " corresponding to path Element {} in the path ",
                nwTpId, currentNode.getNodeId().getValue(), pathElement, e1);
        }
        // Second case : TAPI topology. Try to retrieve Operational mode from TP Uuid or directly from PceNode
        String pceNodeOpMode =
            (getUuidFromInput(nwTpId) != null && currentNode.getXpdrOperationalMode(getUuidFromInput(nwTpId)) != null
                    && !currentNode.getXpdrOperationalMode(getUuidFromInput(nwTpId)).equals("Unknown Mode"))
                ? currentNode.getXpdrOperationalMode(getUuidFromInput(nwTpId))
                : currentNode.getOperationalMode();
        if (pceNodeOpMode != null && !pceNodeOpMode.isBlank()) {
            LOG.info("Succesfully retrieved Operational Mode from PceNode {} : {}",
                currentNode.getNodeId(), pceNodeOpMode);
            return pceNodeOpMode;
        }
        // If none of the case were successfull, use default mode
        //opMode = cu.getPceOperationalModeFromServiceType(CatalogConstant.CatalogNodeType.TSP, serviceType);
        LOG.info("Did not succeed finding network TP {} in Configuration Datastore. Retrieve"
            + " default Operational Mode {} from serviceType {}", nwTpId, opMode, serviceType);
        return opMode;
    }

    private double getLastXpdrMargin(
            CatalogUtils cu, Map<String, Double> signal,
            String nwTpId, String serviceType, PceNode currentNode, String vertice, int pathElement) {
        // Check that accumulated degradations are compatible with TSP performances
        // According to OpenROADM spec :
        // margin = cu.getPceRxTspParameters(opMode, calcCd, Math.sqrt(calcPmd2), Math.sqrt(calcPdl2),
        //              getOsnrDbfromOnsrLin(calcOnsrLin));
        // Calculation modified for pdl according to calculation in Julia's Tool
        double calcOnsrdB = getOsnrDbfromOnsrLin(signal.get("calcOnsrLin").doubleValue());
        LOG.info("Loop Path Element = {}, XPDR, calcosnrdB= {}", pathElement, calcOnsrdB);
        return cu.getPceRxTspParameters(
            getXpdrOpMode(nwTpId, vertice, pathElement, currentNode, serviceType, cu),
            signal.get("calcCd").doubleValue(),
            Math.sqrt(signal.get("calcPmd2").doubleValue()),
            Math.sqrt(signal.get("calcPdl2").doubleValue()),
            calcOnsrdB);
    }

    private double getXpdrRxOsnr(CatalogUtils cu, String nwTpId, String serviceType, PceNode currentNode,
            String vertice, int pathElement) {
        Map<PenaltiesKey, Penalties> penaltiesMap = new HashMap<>();
        return cu.getTspRxOsnr(getXpdrOpMode(nwTpId, vertice, pathElement, currentNode, serviceType, cu), penaltiesMap);
    }

    private void calcXpdrOSNR(
            CatalogUtils cu, Map<String, Double> signal, String nwTpId, String serviceType,
            PceNode currentNode, PceNode nextNode, String vertice, int pathElement, boolean isAend) {
        // If the Xponder operational mode (setOpMode Arg1) is not consistent nor declared in the topology (Network TP)
        // Operational mode is retrieved from the service Type assuming it is supported by the Xponder (setOpMode Arg2)
        String opMode = getXpdrOpMode(nwTpId, vertice, pathElement, currentNode, serviceType, cu);
        // If the operational mode of the ADD/DROP MUX is not consistent nor declared in the topology (Network TP)
        // Operational mode is set by default to standard opMode for ADD SRGs
        if (isAend) {
            this.aendOperationalMode = opMode;
        } else {
            this.zendOperationalMode = opMode;
        }
        String adnMode = setOpMode(nextNode.getOperationalMode(), CatalogConstant.MWWRCORE);
        double calcOnsrLin = cu.getPceTxTspParameters(opMode, adnMode);
        LOG.debug(
            "Transponder {} corresponding to path Element {} is connected to SRG which has {} operational mode",
            currentNode.getNodeId().getValue(), pathElement, adnMode);
        LOG.info("Transponder {} corresponding to path Element {} in the path has a TX OSNR of {} dB",
            currentNode.getNodeId().getValue(), pathElement, getOsnrDbfromOnsrLin(calcOnsrLin));
        // Return the Tx ONSR of the Xponder which results from IB and OOB OSNR contributions
        // and the spacing associated with Xponder operational mode that is needed to calculate OSNR
        signal.put("spacing", Double.valueOf(cu.getPceTxTspChannelSpacing(opMode)));
        signal.put("calcOnsrLin", Double.valueOf(calcOnsrLin));
    }

    private void calcDropContrib(
            CatalogUtils cu, Map<String, Double> signal, PceNode currentNode, PceLink pceLink) {
        //calculation of the SRG contribution for Drop
        LOG.info("calcDropContrib : input calcOnsrLin = {}", signal.get("calcOnsrLin"));
        calcLineDegradation(cu, signal, pceLink);
        Map<String, Double> impairments = cu.getPceRoadmAmpParameters(
            CatalogConstant.CatalogNodeType.DROP,
            setOpMode(currentNode.getOperationalMode(), CatalogConstant.MWWRCORE),
        // If the operational mode of the ADD/DROP MUX is not consistent or not declared in the topology (Network TP)
        // Operational mode is set by default to standard opMode for ADD/DROP SRGs
            signal.get("pwrIn").doubleValue(),
            signal.get("calcCd").doubleValue(),
            signal.get("calcPmd2").doubleValue(),
            signal.get("calcPdl2").doubleValue(),
            signal.get("calcOnsrLin").doubleValue(),
            signal.get("spacing").doubleValue());
        signal.putAll(
            Map.of(
                "calcCd", impairments.get("CD"),
                "calcPmd2", impairments.get("DGD2"),
                "calcPdl2", impairments.get("PDL2"),
                "calcOnsrLin", impairments.get("ONSRLIN")));
        LOG.info("calcDropContrib : output calcOnsrLin = {}", signal.get("calcOnsrLin"));
    }

    private void calcAddContrib(
            CatalogUtils cu, Map<String, Double> signal, PceNode currentNode, PceLink pceLink) {
        //calculation of the SRG contribution for Add
        String srgMode = setOpMode(currentNode.getOperationalMode(), CatalogConstant.MWWRCORE);
        // If the operational mode of the ADD/DROP MUX is not consistent or is not declared in the topology (Network TP)
        // Operational mode is set by default to standard opMode for ADD/DROP SRGs
        CatalogNodeType cnt = CatalogConstant.CatalogNodeType.ADD;
        LOG.info("CalcAddContrib with spanloss = {}, spacing = {}, power correction = {}",
            pceLink.getspanLoss(), signal.get("spacing"), pceLink.getpowerCorrection());
        double pwrOut = cu.getPceRoadmAmpOutputPower(
                cnt, srgMode, pceLink.getspanLoss(), signal.get("spacing").doubleValue(), pceLink.getpowerCorrection());
        //calculation of the SRG contribution either for Add and Drop
        Map<String, Double> impairments = cu.getPceRoadmAmpParameters(cnt, srgMode, 0,
            signal.get("calcCd").doubleValue(), signal.get("calcPmd2").doubleValue(),
            signal.get("calcPdl2").doubleValue(),
            signal.get("calcOnsrLin").doubleValue(), signal.get("spacing").doubleValue());
        signal.putAll(
            Map.of(
                "calcCd", impairments.get("CD"),
                "calcPmd2", impairments.get("DGD2"),
                "calcPdl2", impairments.get("PDL2"),
                "calcOnsrLin", impairments.get("ONSRLIN"),
                "pwrOut", Double.valueOf(pwrOut)));
        LOG.info("CalcAddContrib with signal = {}", signal);
    }

    private void calcBypassContrib(CatalogUtils cu, Map<String, Double> signal,
            PceNode currentNode, PceNode nextNode, PceLink pceLink0, PceLink pceLink1) {
        // If the operational mode of the Degree is not consistent or declared in the topology
        // Operational mode is set by default to standard opMode for Degree, except for the case of CrossDomain interco
        // where one of the link is an express link. In this last case the mode is set to MWMWNNI either TX or RX mode.
        // At that time this mode has not been specified by OR MSA. When it will be, TODO: just need to adjust the
        // expressions in CatalogConstant so that it reflects defined Operational mode.

        // Default value of CNT for impairment calculation is Express
        CatalogNodeType cnt = CatalogConstant.CatalogNodeType.EXPRESS;
        // Default value of Operational mode for degree 1 and 2 are the following
        String degree1Mode = setOpMode(currentNode.getOperationalMode(), CatalogConstant.MWMWCORE);
        if (nextNode == null) {
            //This is the case where the ROADM detected is the last node (Cross-domain interconnection)
            if (pceLink1.getlinkType().equals(OpenroadmLinkType.EXPRESSLINK)) {
                //This is the case of WSS-NNI port interconnection
                cnt = CatalogNodeType.NNIDROP;
                degree1Mode = setOpMode(currentNode.getOperationalMode(), CatalogConstant.MWMWNNITX);
            }
            if (pceLink0.getlinkType().equals(OpenroadmLinkType.EXPRESSLINK)
                    && pceLink1.getlinkType().equals(OpenroadmLinkType.ROADMTOROADM)) {
              //This is the case of ROADM to ROADM line port interconnection / Nothing to dod since impairments were
              //calculated in previous loop when antepenultimate ROADM was detected.
                return;
            }
        }
        if (pceLink0.getlinkType().equals(OpenroadmLinkType.EXPRESSLINK)
            && pceLink1.getlinkType().equals(OpenroadmLinkType.ROADMTOROADM)) {
            // The only case where we have PceLInk0 of Express type and PceLInk1 of Roadm to Roadm Type, (apart when
            // PceNode2 is null, which was handled before is the case of Cross-domain interconnection through WSS-NNI
            // port when Degree 1 is the first ROADM providing NNI port
            cnt = CatalogNodeType.NNIADD;
            degree1Mode = setOpMode(currentNode.getOperationalMode(), CatalogConstant.MWMWNNIRX);
        }

        if (pceLink0.getlinkType().equals(OpenroadmLinkType.ROADMTOROADM)) {
            LOG.info("CalcBypassContrib : calling calcLineDegradation for link = {}", pceLink0);
            calcLineDegradation(cu, signal, pceLink0);
        }
        if (nextNode != null && cnt.equals(CatalogConstant.CatalogNodeType.EXPRESS)) {
            // We are in the standard case case where we have 2 degrees connected through an express link.
            // This includes the line ROADM use case, and the Cross domain use case where the
            // interconnection with the other domain is provided through a line link.
            String degree2Mode = setOpMode(nextNode.getOperationalMode(), CatalogConstant.MWMWCORE);

            if (!degree1Mode.equals(degree2Mode)) {
                LOG.warn("Detected Hybrid ROADM configuration with Degree1 {} of {} operational mode and Degree2 "
                    + "{} of {} operational mode; which corresponds to a ROADM to ROADM NNI port interconnection",
                    currentNode.getNodeId(), degree1Mode, nextNode.getNodeId(), degree2Mode);
            }

            double pwrOut = cu.getPceRoadmAmpOutputPower(cnt, degree2Mode, pceLink1.getspanLoss(),
                signal.get("spacing").doubleValue(), pceLink1.getpowerCorrection());
            // Adds to accumulated impairments the degradation associated with the Express
            // path of ROADM : Degree1, express link, Degree2
            Map<String, Double> impairments = cu.getPceRoadmAmpParameters(cnt, degree2Mode,
                signal.get("pwrIn").doubleValue(), signal.get("calcCd").doubleValue(),
                signal.get("calcPmd2").doubleValue(), signal.get("calcPdl2").doubleValue(),
                signal.get("calcOnsrLin").doubleValue(), signal.get("spacing").doubleValue());
            signal.putAll(
                Map.of(
                    "calcCd", impairments.get("CD"),
                    "calcPmd2", impairments.get("DGD2"),
                    "calcPdl2", impairments.get("PDL2"),
                    "calcOnsrLin", impairments.get("ONSRLIN"),
                    "pwrOut", Double.valueOf(pwrOut)));
            LOG.info("CalcBypassContrib : signal = {}", signal);
        } else {
            // These are the cross domain use cases (first or last Node) where the interconnection is provided on
            // a WSS-NNI port
            double pwrOut = cu.getPceRoadmAmpOutputPower(cnt, degree1Mode, pceLink1.getspanLoss(),
                signal.get("spacing").doubleValue(), pceLink1.getpowerCorrection());
            // Adds to accumulated impairments the degradation associated with the Express
            // path of ROADM : Degree1, open express link available through WSS-NNI port
            Map<String, Double> impairments = cu.getPceRoadmAmpParameters(cnt, degree1Mode,
                signal.get("pwrIn").doubleValue(), signal.get("calcCd").doubleValue(),
                signal.get("calcPmd2").doubleValue(), signal.get("calcPdl2").doubleValue(),
                signal.get("calcOnsrLin").doubleValue(), signal.get("spacing").doubleValue());
            signal.putAll(
                Map.of(
                    "calcCd", impairments.get("CD"),
                    "calcPmd2", impairments.get("DGD2"),
                    "calcPdl2", impairments.get("PDL2"),
                    "calcOnsrLin", impairments.get("ONSRLIN"),
                    "pwrOut", Double.valueOf(pwrOut)));
        }
    }


    private void calcLineDegradation(CatalogUtils cu, Map<String, Double> signal, PceLink pceLink) {
        // Calculate degradation accumulated across incoming Link and add them to
        // accumulated impairments
        // This also includes Non Linear Contribution from the path
        signal.putAll(Map.of(
            "pwrIn", Double.valueOf(signal.get("pwrOut").doubleValue() - pceLink.getspanLoss()),
            "calcCd", Double.valueOf(signal.get("calcCd").doubleValue() + pceLink.getcd()),
            "calcPmd2", Double.valueOf(signal.get("calcPmd2").doubleValue() + pceLink.getpmd2()),
            "calcOnsrLin", Double.valueOf(
                signal.get("calcOnsrLin").doubleValue()
                + cu.calculateNLonsrContribution(
                    signal.get("pwrOut").doubleValue(), pceLink.getLength(), signal.get("spacing").doubleValue()))));
    }

    private double getOsnrDbfromOnsrLin(double osnrLu) {
        return 10 * Math.log10(1 / osnrLu);
    }

    /**
     * Compute spectrum occupation for path.
     * Sets Bits of the returned Bitset to either AVAILABLE_SLOT_VALUE or USED_SLOT_VALUE in order to reflect
     * spectrum occupation.
     *
     * @param path                    the path for which we get spectrum assignment.
     * @param allPceNodes             all optical nodes.
     * @param spectralWidthSlotNumber number of slot for spectral width. Depends on
     *                                service type.
     * @param subscriber              will be notified about errors.
     * @param centerFreqGranularityCollection  collection of authorized central-frequency granularity.
     * @return a SpectrumUsage record, which is an association of a BitSet object which represents the spectrum
     *         occupation and a Collection of supported Center Frequency Granularities.
     */
    public SpectrumUsage computeSpectrumOccupation(GraphPath<String, PceGraphEdge> path,
            Map<NodeId, PceNode> allPceNodes, int spectralWidthSlotNumber, Subscriber subscriber,
            Collection centerFreqGranularityCollection) {
        LOG.debug("Processing path {} with length {}", path, path.getLength());
        Set<PceNode> pceNodes = new LinkedHashSet<>();

        for (PceGraphEdge edge : path.getEdgeList()) {
            NodeId srcId = new NodeId(edge.link().getSourceId());
            NodeId dstId = new NodeId(edge.link().getDestId());
            LOG.debug("Processing {} to {}", srcId.getValue(), dstId.getValue());
            if (allPceNodes.containsKey(srcId)) {
                pceNodes.add(allPceNodes.get(srcId));
            }
            if (allPceNodes.containsKey(dstId)) {
                pceNodes.add(allPceNodes.get(dstId));
            }
        }

        CapabilityCollection mcCapabilityCollection = new McCapabilityCollection(
                message -> subscriber.event(Level.ERROR, message));
        byte[] freqMap = new byte[GridConstant.NB_OCTECTS];
        Arrays.fill(freqMap, (byte) GridConstant.AVAILABLE_SLOT_VALUE);
        BitSet result = BitSet.valueOf(freqMap);
        Arrays.fill(freqMap, (byte) GridConstant.USED_SLOT_VALUE);
        BitSet occupied = BitSet.valueOf(freqMap);
        BitSet pceNodeFreqMap;
        for (PceNode pceNode : pceNodes) {
            LOG.debug("Processing PCE node {}", pceNode);

            if (!pceNode.isContentionLessSrg()) {
                pceNodeFreqMap = pceNode.getBitSetData();
                LOG.debug("Pce node bitset {}", pceNodeFreqMap);

                if (pceNodeFreqMap != null) {
                    result.and(pceNodeFreqMap);
                    LOG.debug("intermediate bitset {}", result);
                }
            } else {
                LOG.debug("PCE node {} is a contentionless srg, skipping available frequency map.", pceNode);
            }
            McCapability mcCapability = pceNode.mcCapabilities();
            centerFreqGranularityCollection.add(mcCapability.centerFrequencyGranularity());
            mcCapabilityCollection.add(mcCapability);

            String pceNodeVersion = pceNode.getVersion();

            LOG.debug("Node {}: version is {}, mc-capabilities: {}",pceNode.getNodeId(), pceNodeVersion, mcCapability);
        }

        LOG.debug("Available bitset on nodes: {}", result);

        if (result.isEmpty()) {
            subscriber.error("No frequencies available");
            return new SpectrumUsage(occupied, centerFreqGranularityCollection, subscriber);
        }

        result = mcCapabilityCollection.usableFrequencyRange(
                result,
                GridConstant.GRANULARITY,
                GridConstant.START_EDGE_FREQUENCY_THZ,
                GridConstant.EFFECTIVE_BITS);

        LOG.debug("Available bitset on nodes supported by McCapabilities: {}", result);

        if (result.isEmpty()) {
            subscriber.error("No frequencies available (restricted by McCapabilities)");
            return new SpectrumUsage(occupied, centerFreqGranularityCollection, subscriber);
        }

        int slotCount = clientInput.slotWidth(spectralWidthSlotNumber);

        if (!mcCapabilityCollection.isCompatibleService(GridConstant.GRANULARITY, slotCount)) {
            return new SpectrumUsage(occupied, centerFreqGranularityCollection, subscriber);
        }

        Select frequencySelectionFactory = new FrequencySelectionFactory();

        BitSet assignableBitset = frequencySelectionFactory.availableFrequencies(
                clientInput,
                spectrumConstraint,
                result);

        LOG.info("Assignable bitset: {}", assignableBitset);
        return new SpectrumUsage(assignableBitset, centerFreqGranularityCollection, subscriber);
    }

    /**
     * Get spectrum assignment for path.
     *
     * @param path                    the path for which we get spectrum assignment.
     * @param allPceNodes             all optical nodes.
     * @param spectralWidthSlotNumber number of slot for spectral width. Depends on
     *                                service type.
     * @param subscriber              will be notified about errors.
     * @return a spectrum assignment object which contains begin and end index. If
     *         no spectrum assignment found, beginIndex = stopIndex = 0
     */
    public SpectrumAssignment getSpectrumAssignment(GraphPath<String, PceGraphEdge> path,
            Map<NodeId, PceNode> allPceNodes, int spectralWidthSlotNumber, Subscriber subscriber) {
        boolean isFlexGrid = true;
        Collection centerFrequencyGranularityCollection = new CenterFrequencyGranularityCollection(50);

        SpectrumUsage spectrumUsage = computeSpectrumOccupation(path, allPceNodes, spectralWidthSlotNumber, subscriber,
            centerFrequencyGranularityCollection);

        if (spectrumUsage.spectrumOccupation.isEmpty()) {
            return createEmptySpectrumAssignment();
        }

        return computeBestSpectrumAssignment(
                spectrumUsage.spectrumOccupation,
                clientInput.slotWidth(spectralWidthSlotNumber),
                spectrumUsage.centerFrequencyGranularityCollection().slots(GridConstant.GRANULARITY),
                isFlexGrid,
                spectrumUsage.subscriber);
    }

    private SpectrumAssignment createEmptySpectrumAssignment() {
        return new SpectrumAssignmentBuilder()
                .setBeginIndex(Uint16.valueOf(0))
                .setStopIndex(Uint16.valueOf(0))
                .setFlexGrid(true)
                .build();
    }

    /**
     * Compute spectrum assignment from spectrum occupation for spectral width.
     *
     * @param spectrumOccupation                   the spectrum occupation BitSet.
     * @param spectralWidthSlotNumber              the nb slots for spectral width.
     * @param nrOfSlotsSeparatingCenterFrequencies The nr of slots separating each central frequency.
     * @param isFlexGrid                           true if flexible grid, false otherwise.
     * @param subscriber                           will be notified about errors.
     * @return a spectrum assignment object which contains begin and stop index. If
     *         no spectrum assignment found, beginIndex = stopIndex = 0
     */
    public SpectrumAssignment computeBestSpectrumAssignment(BitSet spectrumOccupation, int spectralWidthSlotNumber,
            int nrOfSlotsSeparatingCenterFrequencies, boolean isFlexGrid, Subscriber subscriber) {

        Base baseFrequency = new BaseFrequency();
        Assign assignSpectrum = new AssignSpectrumHighToLow(new SpectrumIndex());

        Range range = assignSpectrum.range(
                GridConstant.EFFECTIVE_BITS,
                baseFrequency.referenceFrequencySpectrumIndex(
                        GridConstant.CENTRAL_FREQUENCY_THZ,
                        GridConstant.START_EDGE_FREQUENCY_THZ,
                        GridConstant.GRANULARITY
                ),
                spectrumOccupation,
                nrOfSlotsSeparatingCenterFrequencies,
                spectralWidthSlotNumber
        );

        if (range.lower() == 0 && range.upper() == 0) {
            subscriber.event(Level.ERROR, "No frequencies available.");
        }

        return new SpectrumAssignmentBuilder()
                .setBeginIndex(Uint16.valueOf(range.lower()))
                .setStopIndex(Uint16.valueOf(range.upper()))
                .setFlexGrid(isFlexGrid)
                .build();
    }

    public Double getTpceCalculatedMargin() {
        return tpceCalculatedMargin;
    }

    public String getAendOperationalMode() {
        return aendOperationalMode;
    }

    public String getZendOperationalMode() {
        return zendOperationalMode;
    }

    public void setPceOperMode(String pceOperationalMode) {
        this.pceOperMode = pceOperationalMode;
    }

    public Map<Integer, AToZImpairmentsBuilder> getAtoZSubPathImpairments() {
        return this.atoZSubPathImpairments;
    }

    public Map<Integer, ZToAImpairmentsBuilder> getZtoASubPathImpairments() {
        return this.ztoASubPathImpairments;
    }

    public void clearOpenRoadmAtoZSubPathImpairments() {
        this.atoZSubPathImpairments.clear();
    }

    public void clearOpenRoadmZtoASubPathImpairments() {
        this.ztoASubPathImpairments.clear();
    }

    private Uuid getUuidFromInput(String inString) {
        if (inString == null) {
            return null;
        }
        Uuid outUuid = null;
        Pattern uuidRegex =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
        if (uuidRegex.matcher(inString).matches()) {
            outUuid = new Uuid(inString);
        }
        return outUuid;
    }

    public record SpectrumUsage(BitSet spectrumOccupation, Collection centerFrequencyGranularityCollection,
            Subscriber subscriber) {}

    public static byte[] toByteArray(BitSet bitset) {
        byte[] bytes = new byte[bitset.length() / 8 + 1];
        for (int index = 0; index < bitset.length(); index++) {
            if (bitset.get(index)) {
                // If reverse order
                //bytes[bytes.length - index / 8 - 1] |= 1 << (index % 8);
                // with same order (our assumption here)
                bytes[index / 8] |= 1 << (index % 8);
            }
        }
        return bytes;
    }

}
