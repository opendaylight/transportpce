/*
 * Copyright © 2026 Orange, Inc. and others.  All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package org.opendaylight.transportpce.pce.orchestrator;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.opendaylight.transportpce.common.StringConstants;
import org.opendaylight.transportpce.common.catalog.CatalogUtils;
import org.opendaylight.transportpce.pce.graph.PceGraph.PathElement;
import org.opendaylight.transportpce.pce.graph.PceGraph.SubGraphPath;
import org.opendaylight.transportpce.pce.graph.PceGraphEdge;
import org.opendaylight.transportpce.pce.networkanalyzer.PceLink;
import org.opendaylight.transportpce.pce.networkanalyzer.PceNode;
import org.opendaylight.transportpce.pce.networkanalyzer.PceResult;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.or.network.augmentation.rev250902.TerminationPoint1;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.or.network.augmentation.rev250902.TerminationPoint2;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRequestInput;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.PathComputationRequestInputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.computation.request.input.ServiceAEnd;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.computation.request.input.ServiceAEndBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.computation.request.input.ServiceZEnd;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.path.computation.request.input.ServiceZEndBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.second.step.hybrid.pc.result.AggregatedPathDescriptionBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.second.step.hybrid.pc.result.OlsServiceCreateInputBuilder;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.second.step.hybrid.pc.result.aggregated.path.description.CdServicePathDescription;
import org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910.second.step.hybrid.pc.result.aggregated.path.description.CdServicePathDescriptionKey;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.node.types.rev210528.NodeIdType;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.ConnectionType;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.sdnc.request.header.SdncRequestHeaderBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.service.endpoint.RxDirection;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.service.endpoint.RxDirectionKey;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.service.endpoint.TxDirection;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.service.endpoint.TxDirectionKey;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530.service.port.PortBuilder;
import org.opendaylight.yang.gen.v1.http.org.openroadm.common.state.types.rev191129.State;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.ServiceCreateInput;
import org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530.ServiceCreateInputBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.DomainTypeEnum;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.CdServices;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.CdServicesBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.CdServicesKey;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.cd.services.DestinationBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.cd.services.ImpairmentParametersBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.cd.services.SourceBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.cd.services.impairment.parameters.AToZImpairmentsBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.cross.domain.service.attributes.cd.services.impairment.parameters.ZToAImpairmentsBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.AToZDirection;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.AToZDirectionBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.ZToADirection;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.ZToADirectionBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.atoz.direction.AToZ;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.atoz.direction.AToZBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.atoz.direction.AToZKey;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.ztoa.direction.ZToA;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.ztoa.direction.ZToABuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.path.description.ztoa.direction.ZToAKey;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.pce.resource.Resource;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.pce.resource.ResourceBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.pce.resource.resource.resource.Node;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription.rev260422.pce.resource.resource.resource.NodeBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.PceMetric;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.service.endpoint.sp.RxDirectionBuilder;
import org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.service.types.rev260910.service.endpoint.sp.TxDirectionBuilder;
import org.opendaylight.yang.gen.v1.urn.ietf.params.xml.ns.yang.ietf.network.rev180226.NodeId;
import org.opendaylight.yang.gen.v1.urn.ietf.params.xml.ns.yang.ietf.network.topology.rev180226.TpId;
import org.opendaylight.yang.gen.v1.urn.ietf.params.xml.ns.yang.ietf.network.topology.rev180226.networks.network.node.TerminationPoint;
import org.opendaylight.yang.gen.v1.urn.onf.otcc.yang.tapi.common.rev221121.Uuid;
import org.opendaylight.yangtools.yang.common.Uint8;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Singleton class responsible for aggregating cross-domain path computationsresults.
 * Results include impairments and path descriptions stored in different maps for OpenROADM and TAPI domains.
 */
public final class PceCrossDomainPathAggregator {

    private enum Direction {
        ATOZ, ZTOA;
    }

    private enum ImpairementType {
        OR, Total;
    }

    private static PceCrossDomainPathAggregator instance;
    /* Logging. */
    private static final Logger LOG = LoggerFactory.getLogger(PceCrossDomainPathAggregator.class);
    private Map<Integer, List<PathElement>> pathElementMap = new HashMap<>();
    // Storage of impairment results (OpenROADM domains) for each KorderPath (FirstKey)
    // and each domains (2NdKey is domain order).
    private Map<Integer, Map<Integer, AToZImpairmentsBuilder>> openRoadmAtoZSubPathImpairments = new HashMap<>();
    private Map<Integer, Map<Integer, ZToAImpairmentsBuilder>> openRoadmZtoASubPathImpairments = new HashMap<>();
    private Map<Integer, Map<Integer, AToZImpairmentsBuilder>> tapiAtoZSubPathImpairments = new HashMap<>();
    private Map<Integer, Map<Integer, ZToAImpairmentsBuilder>> tapiZtoASubPathImpairments = new HashMap<>();
    private Map<Integer, Map<Integer, AToZDirection>> atoZPathDescription = new HashMap<>();
    private Map<Integer, Map<Integer, ZToADirection>> ztoAPathDescription = new HashMap<>();
    private Map<Integer, Map<Integer, SubGraphPath>> subGraphPathMap = new HashMap<>();
    private List<Integer> prunedKorderList = new ArrayList<>();
    private AggregatedPathDescriptionBuilder aggPathDescription = new AggregatedPathDescriptionBuilder();
    private PathComputationRequestInput pcri = null;
    private OlsServiceCreateInputBuilder olssciBldr = null;
    private Map<NodeId, PceNode> allpceNodes = null;
    private int kpathorderMax = 0;
    private Map<Integer, ServiceCreateInput> servInputMap = new HashMap<>();

    private boolean isFirstStepHybrid = false;
    private boolean isSecondStepHybrid = false;
    private boolean isSecondStepSuccessfullyFinished = false;
    private boolean tapiServiceSuccessfullyRendered = false;
    private boolean isSecondStepAborted = false;
    private ConnectionType connectionType;

    private static final String SUFFIXSERVICENAME = "-SUBSERVICE-";

    private PceCrossDomainPathAggregator() {

    }

    /**
     * Retrieves the singleton instance of the aggregator.
     *
     * @return the singleton instance of {@link PceCrossDomainPathAggregator}
     */
    public static synchronized PceCrossDomainPathAggregator getInstance() {
        if (instance == null) {
            instance = new PceCrossDomainPathAggregator();
        }
        return instance;
    }

    // Checks that impairments calculated on OpenROADM sub-path do not exceed what the device performance allow.
    // If this is the case remove from all subPathImpairment maps the korder path
    // Allows to simplify path computation in TAPI domain to avoid computing unnecessary path in TAPI domains
    /**
     * Prunes impairments in open ROADM domains based on device performance constraints.
     *   - Checks that impairments calculated on OpenROADM sub-path do not exceed what the device performance allow.
     *   - If this is the case remove from all subPathImpairment maps the korder path.
     * Allows to simplify path computation in TAPI domain to avoid computing unnecessary path in TAPI domains.
     *
     * @param cu the catalog utility used to retrieve devices' performances and to check impairment.
     */
    public void pruneOpenROADMimpairments(CatalogUtils cu) {
        // Calls checkImpairments to cleanup AtoZSubImpaiment & Subgraph  maps as well as pathElementList
        List<Integer> intPrunedKorderList = new ArrayList<>();
        for (int korder = 0; korder < openRoadmAtoZSubPathImpairments.size(); korder ++) {
            double margin1 = checkImpairments(korder, cu,
                PceCrossDomainPathAggregator.Direction.ATOZ, PceCrossDomainPathAggregator.ImpairementType.OR);
            double margin2 = checkImpairments(korder, cu,
                PceCrossDomainPathAggregator.Direction.ZTOA, PceCrossDomainPathAggregator.ImpairementType.OR);
            if (margin1 >= 0 && margin2 >= 0) {
                //Path is valid, and shall not be prune
                intPrunedKorderList.add(korder);
            } else {
                //Path is not valid, and shall be pruned, do nothing
            }
            korder++;
        }
        this.kpathorderMax = intPrunedKorderList.size();
        if (prunedKorderList.size() == openRoadmAtoZSubPathImpairments.size()) {
            return;
        }
        LOG.info("In PCDPA {} paths corresponding to Korder of the list {} have been validated",
            prunedKorderList.size(), prunedKorderList);
        openRoadmAtoZSubPathImpairments.entrySet().stream().filter(Imp -> intPrunedKorderList.contains(Imp.getKey()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        openRoadmZtoASubPathImpairments.entrySet().stream().filter(Imp -> intPrunedKorderList.contains(Imp.getKey()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        tapiAtoZSubPathImpairments.entrySet().stream().filter(Imp -> intPrunedKorderList.contains(Imp.getKey()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        tapiZtoASubPathImpairments.entrySet().stream().filter(Imp -> intPrunedKorderList.contains(Imp.getKey()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        pathElementMap.entrySet().stream().filter(Imp -> intPrunedKorderList.contains(Imp.getKey()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        this.kpathorderMax = openRoadmAtoZSubPathImpairments.size();
        prunedKorderList.clear();
        prunedKorderList.addAll(intPrunedKorderList);
    }

    /**
     * Checks the end-to-end path impairments for a given path order.
     *
     * @param korder the path order index
     * @param cu the catalog utility for impairment calculations
     * @return the result of the impairment check encapsulated in {@link PceResult}
     */
    public PceResult checkE2EpathImpairments(int korder, CatalogUtils cu, PceResult pceResult) {
        // When a path has been analyzed through checkPath in the TAPI PCE, we need to check E2E path consistency
        // and if the path is consistent return true; otherwise false, which makes Graph.calcPath iterate through next
        //path. Korder is used to retrieve the corresponding OpenROADM impairments in Maps.

        double margin = calculateE2Emargin(korder, cu);
        if (margin >= 0) {
            LOG.info("Path found spanning accross TapiDomain for path of Korder = {}", korder);
            pceResult.success();
            return pceResult;
        }
        pceResult.error("No path found spanning accross TapiDomain for path of Korder = " + korder);
        pceResult.setLocalCause(PceResult.LocalCause.NO_PATH_EXISTS);
        return pceResult;
    }

    /**
     * Retrieves the description of the open ROADM path for a given path order.
     *
     * @param korder the path order index
     * @return a map of domain identifiers (N) to their corresponding list of Pcelinks
     */
    public Map<Integer, List<PceLink>> getOpenRoadmPathDescription(int korder) {
        if (subGraphPathMap.get(korder) == null) {
            LOG.info("Error pruning SubgraphPathMap in PCDPA : SubgraphPathMap({}) is null", korder);
            return new HashMap<>();
        }
        Map<Integer, SubGraphPath> openRoadmSubgraphPathMap = subGraphPathMap.get(korder).entrySet()
            .stream().filter(entry -> entry.getValue().domainType().equals(DomainTypeEnum.Openroadm))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        Map<Integer, List<PceLink>> mapOfAtoZpath = new HashMap<>();
        for (Map.Entry<Integer, SubGraphPath> entryN : openRoadmSubgraphPathMap.entrySet()) {
            mapOfAtoZpath.put(
                entryN.getKey(),
                entryN.getValue().edgeList().stream().map(PceGraphEdge::link).toList());
        }
        LOG.info("IN PCDPA found A to Z OpenROADM Sub-Path {}", mapOfAtoZpath);
        return mapOfAtoZpath;
    }

    /**
     * Retrieves the description of the TAPI path for a given path order.
     *
     * @param korder the path order index
     * @return a map of domain identifiers (N)to their corresponding list of links, or null if multiple TAPI subdomains
     *         are detected : only one TAPI domain supported!
     */
    public Map<Integer, List<PceLink>> getTapiPathDescription(int korder) {
        if (subGraphPathMap.get(korder) == null) {
            LOG.info("Error pruning SubgraphPathMap in PCDPA : SubgraphPathMap({}) is null", korder);
            return new HashMap<>();
        }
        Map<Integer, SubGraphPath> tapiSubgraphPathMap = subGraphPathMap.get(korder).entrySet()
            .stream().filter(entry -> entry.getValue().domainType().equals(DomainTypeEnum.TapiSbi))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        if (tapiSubgraphPathMap.size() > 1) {
            LOG.error("Detection of Different TAPI subdomains interconnected: unsupported Feature");
            return null;
        }
        Map<Integer, List<PceLink>> mapOfAtoZpath = new HashMap<>();
        for (Map.Entry<Integer, SubGraphPath> entryN : tapiSubgraphPathMap.entrySet()) {
            mapOfAtoZpath.put(
                entryN.getKey(),
                entryN.getValue().edgeList().stream().map(PceGraphEdge::link).toList());
        }
        LOG.info("IN PCDPA found A to Z Tapi Sub-Path {}", mapOfAtoZpath);
        return mapOfAtoZpath;
    }

    /**
     * Builds cross-domain service descriptions for a given path order.
     *
     * @param korder the path order index
     * @return a map of service keys to cross-domain service descriptions
     */
    public Map<CdServicesKey, CdServices> buildCdService(int korder) {
        Map<CdServicesKey, CdServices> cdServiceMap = new HashMap<>();
        if (subGraphPathMap.get(korder) == null) {
            LOG.info("Error building CrossDomainService in PCDPA : SubgraphPathMap({}) is null", korder);
            return cdServiceMap;
        }
        for (Map.Entry<Integer, SubGraphPath> entryN : subGraphPathMap.get(korder).entrySet()) {
            if (entryN == null || entryN.getValue() == null) {
                continue;
            }
            LOG.info("PCDPA DEBUG building CDS Container SubgraphPathMap({})= {}", korder, subGraphPathMap.get(korder));
            DomainTypeEnum domaintype;
            Map<Integer, AToZImpairmentsBuilder> atozImpBldrMap = openRoadmAtoZSubPathImpairments
                .getOrDefault(korder, new HashMap<>());
            Map<Integer, ZToAImpairmentsBuilder> ztoaImpBldrMap = openRoadmZtoASubPathImpairments
                .getOrDefault(korder, new HashMap<>());
            SourceBuilder srcBldr = new SourceBuilder();
            DestinationBuilder dstBldr = new DestinationBuilder();
            if (!atozImpBldrMap.isEmpty() && ! ztoaImpBldrMap.isEmpty()
                    && atozImpBldrMap.get(entryN.getKey()) != null && ztoaImpBldrMap.get(entryN.getKey()) != null) {
                LOG.info("PCDPA build CDS Container ORatozImpairmentBuilder ({})norder({})= {}",
                    korder, entryN.getValue().norder(), atozImpBldrMap.get(entryN.getKey()).build());
                domaintype = DomainTypeEnum.Openroadm;
                srcBldr.setSrcNodeId(entryN.getValue().intermediateGraphPath().getStartVertex());
                srcBldr.setSrcTpId(entryN.getValue().intermediateGraphPath().getEdgeList().iterator().next()
                    .link().getSourceTP());
                dstBldr.setDestNodeId(entryN.getValue().intermediateGraphPath().getEndVertex());
                dstBldr.setDestTpId(entryN.getValue().intermediateGraphPath().getEdgeList().get(
                    entryN.getValue().intermediateGraphPath().getEdgeList().size() - 1).link().getDestTP());
            } else {
                if (tapiAtoZSubPathImpairments.getOrDefault(korder, new HashMap<>()).isEmpty()
                        || tapiZtoASubPathImpairments.getOrDefault(korder, new HashMap<>()).isEmpty()
                        || tapiAtoZSubPathImpairments.getOrDefault(korder, new HashMap<>()).get(entryN.getKey()) == null
                        || tapiZtoASubPathImpairments.getOrDefault(korder, new HashMap<>()).get(entryN.getKey()) == null
                ) {
                    LOG.info("PCDPA build CDS Container Tapi-atozImpairmentBuilder ({})norder({})is empty or null",
                        korder, entryN.getValue().norder());
                    return null;
                }
                atozImpBldrMap = tapiAtoZSubPathImpairments.getOrDefault(korder, new HashMap<>());
                ztoaImpBldrMap = tapiZtoASubPathImpairments.getOrDefault(korder, new HashMap<>());
                domaintype = DomainTypeEnum.TapiSbi;
                List<PceGraphEdge> edges = entryN.getValue().intermediateGraphPath().getEdgeList();
                if (!edges.isEmpty()) {
                    PceLink firstLink = edges.iterator().next().link();
                    srcBldr.setSrcSupNodeUuid(firstLink.getsourceNetworkSupNodeId());
                    //srcBldr.setSrcTopoUuid(((PceTapiLink) firstLink).getTopologyUuid().getValue());
                    srcBldr.setSrcTopoUuid(StringConstants.SBI_TAPI_TOPOLOGY_UUID.getValue());
                    srcBldr.setSrcTpUuid(firstLink.getSourceTP());
                    srcBldr.setSrcTpId(entryN.getValue().intermediateGraphPath().getEdgeList().iterator().next()
                        .link().getSourceTP());
                    srcBldr.setSrcNodeId(entryN.getValue().intermediateGraphPath().getStartVertex());
                    dstBldr.setDestNodeId(entryN.getValue().intermediateGraphPath().getEndVertex());
                    dstBldr.setDestTpId(entryN.getValue().intermediateGraphPath().getEdgeList().get(
                        entryN.getValue().intermediateGraphPath().getEdgeList().size() - 1).link().getDestTP());
                    PceLink lastLink = edges.get(entryN.getValue().intermediateGraphPath().getEdgeList().size() - 1)
                        .link();
                    dstBldr.setDestSupNodeUuid(lastLink.getdestNetworkSupNodeId());
                    //dstBldr.setDestTopoUuid(((PceTapiLink) lastLink).getTopologyUuid().getValue());
                    dstBldr.setDestTopoUuid(StringConstants.SBI_TAPI_TOPOLOGY_UUID.getValue());
                    dstBldr.setDestTpUuid(lastLink.getDestTP());
                }
            }

            CdServicesBuilder cdsbldr = new CdServicesBuilder()
                .setCdServiceId(Uint8.valueOf(entryN.getKey()))
                .setTopologyDomain(domaintype)
                .setCalculatedImpairments(true)
                .setSource(srcBldr.build())
                .setDestination(dstBldr.build())
                .setImpairmentParameters(new ImpairmentParametersBuilder()
                    .setAToZImpairments(atozImpBldrMap.get(entryN.getKey()).build())
                    .setZToAImpairments(ztoaImpBldrMap.get(entryN.getKey()).build())
                    .build());
            cdServiceMap.put(new CdServicesKey(Uint8.valueOf(entryN.getKey())), cdsbldr.build());
        }
        LOG.info("CD-DEBUG : in PCDPA build Cross-domain-service Container {}", cdServiceMap);
        return cdServiceMap;
    }

    /**
     * Prunes the path element map by removing entries that are not valid after impairment pruning.
     * - Impairment pruning consist in verifying accumulated degradations on the portion of the path that crosses
     *   OpenROADM domain for all K paths, and eliminate all of the Korder paths that exceed tolerated degradations.
     *
     * @return the pruned map of path elements
     */
    public Map<Integer, List<PathElement>> prunePathElementMap() {
        // After pruneOpenROADMimpairments has been purging from the list of Path for which a path needs to be found
        // in TAPI domain, the path that are not good candidate need to be removed from the PathElemnt Map of PceGraph
        if (pathElementMap.size() == prunedKorderList.size()) {
            return pathElementMap;
        }
        LOG.info("In PCDPA remove {} invalid path (incompatible impairments on OpenROADM domain) from PathElementMap",
            pathElementMap.size() - prunedKorderList.size());
        pathElementMap.entrySet().stream()
            .filter(pathElt -> prunedKorderList.contains(pathElt.getKey()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return pathElementMap;
    }

    /**
     * Builds a path computation request input for a specific path order and node order.
     * The PathComputationRequestInput is used to exercise the Path computation in the second step of Cross-domain
     * hybrid path computation : this shall trigger path computation using TAPI PCE running on detailed TAPI topology.
     *
     * @param korder the path order index
     * @param norder the sub-path order index in the list of sub-path
     * @return the constructed {@link PathComputationRequestInput} or null if construction fails
     */
    public PathComputationRequestInput buildPathComputationRequestCreateInput(int korder, int norder) {
        if (subGraphPathMap.get(korder) == null || subGraphPathMap.get(korder).isEmpty()) {
            LOG.error("IN PCDPA, Map of SubgraphPath is null or empty");
            return null;
        }
        LOG.info("PCDPA.buildPCRCInput, SubgraphPathMap of korder {} has size of {} with following domains {}",
            korder, subGraphPathMap.get(korder).size(),
            subGraphPathMap.get(korder).entrySet().stream().map(entry -> entry.getValue().domainType()).toList());
        Map<Integer, SubGraphPath> tapiSubgraphPathMap = subGraphPathMap.get(korder).entrySet()
            .stream().filter(entry -> entry.getValue().domainType().equals(DomainTypeEnum.TapiSbi))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        if (tapiSubgraphPathMap.size() > 1) {
            LOG.error("IN PCDPA, Detection of Different TAPI subdomains interconnected: unsupported Feature");
            return null;
        }
        if (tapiSubgraphPathMap.isEmpty()) {
            LOG.error("IN PCDPA, No TAPI subdomains found");
            return null;
        }
        SubGraphPath subGraphPath = tapiSubgraphPathMap.entrySet().iterator().next().getValue();
        LOG.info("PCDPA.buildPCRInput, Tapi SubgraphPathMap of korder {} = {}", korder, subGraphPath);
        if (subGraphPath == null || subGraphPath.edgeList() == null) {
            LOG.error("CD-DEBUG:In PCDPA, subGraphPath doesn't include any path for TAPI domain");
            return null;
        }
        if (subGraphPath.edgeList().isEmpty() && (subGraphPath.precedingEdge() == null
                || subGraphPath.succeedingEdge() == null)) {
            LOG.error("CD-DEBUG:In PCDPA, subGraphPath TAPI domain has empty EdgeList & no preceding/succeeding Edge");
            return null;
        }
        String firstTpId = "";
        String lastTpId = "";
        if (subGraphPath.precedingEdge() == null) {
            firstTpId = subGraphPath.edgeList().get(0).link().getSourceTP();
        } else {
            firstTpId = subGraphPath.precedingEdge().link().getDestTP();
        }
        if (subGraphPath.succeedingEdge() == null) {
            lastTpId = subGraphPath.edgeList().get(subGraphPath.edgeList().size() - 1).link().getDestTP();
        } else {
            lastTpId = subGraphPath.succeedingEdge().link().getSourceTP();
        }
        if (firstTpId == null || lastTpId == null) {
            LOG.error("In PCDPA, fail to find TpIds of TAPI Path's ends for path {}", korder);
            return null;
        }
        TerminationPoint tp = PceCrossDomainOrchestrator.getInstance(null, null, null)
            .getTapiSbiNodeTPinORTopology(new TpId(firstTpId), StringConstants.OPENROADM_TOPOLOGY);
        if (tp == null) {
            LOG.info("Fail to find first TP {} of PceGraphEdge in Datastore, abort 2nd Step of Hybrid Path Computation",
                firstTpId);
            return null;
        }

        String aclli = tp.augmentation(TerminationPoint1.class).getSupportingNodeUuid();
        String nodeAid = tp.augmentation(TerminationPoint2.class).getSupportingNodeName();
        String tpAuuid = UUID.nameUUIDFromBytes(firstTpId.getBytes(StandardCharsets.UTF_8)).toString();

        ServiceAEndBuilder serviceAEndBldr = new ServiceAEndBuilder(pcri.getServiceAEnd());
        serviceAEndBldr.setClli(aclli);
        serviceAEndBldr.setNodeId(nodeAid);
        serviceAEndBldr.setTxDirection(new TxDirectionBuilder().setLogicalConnectionPoint(tpAuuid).build());
        serviceAEndBldr.setRxDirection(new RxDirectionBuilder().setLogicalConnectionPoint(tpAuuid).build());

        tp = PceCrossDomainOrchestrator.getInstance(null, null, null)
            .getTapiSbiNodeTPinORTopology(new TpId(lastTpId), StringConstants.OPENROADM_TOPOLOGY);
        if (tp == null) {
            LOG.info("Fail to find last TP {} of PceGraphEdge in Datastore, abort 2nd Step of Hybrid Path Computation",
                lastTpId);
            return null;
        }

        String zclli = tp.augmentation(TerminationPoint1.class).getSupportingNodeUuid();
        String nodeZid = tp.augmentation(TerminationPoint2.class).getSupportingNodeName();
        String tpZuuid = UUID.nameUUIDFromBytes(lastTpId.getBytes(StandardCharsets.UTF_8)).toString();

        ServiceZEndBuilder serviceZEndBldr = new ServiceZEndBuilder(pcri.getServiceZEnd());
        //serviceZEndBldr.setNodeId(nodeZid);
        serviceZEndBldr.setClli(zclli);
        serviceZEndBldr.setNodeId(nodeZid);
        serviceZEndBldr.setTxDirection(new TxDirectionBuilder().setLogicalConnectionPoint(tpZuuid).build());
        serviceZEndBldr.setRxDirection(new RxDirectionBuilder().setLogicalConnectionPoint(tpZuuid).build());

        String serviceName = getUuidFromInput(
            pcri.getServiceName() + SUFFIXSERVICENAME + norder).getValue();

        PathComputationRequestInput secondStepPcri = new PathComputationRequestInputBuilder()
            .setServiceName(serviceName)
            .setResourceReserve(pcri.getResourceReserve())
            .setServiceHandlerHeader(pcri.getServiceHandlerHeader())
            // For TAPI path computation ignore Constraint in a firts step (too complex to analyze whether the
            // expressed constraints apply to OR or TAPI domain!
            .setHardConstraints(null)
            .setSoftConstraints(null)
            .setPceRoutingMetric(PceMetric.TEMetric)
            .setCustomerName(pcri.getCustomerName())
            .setServiceAEnd(serviceAEndBldr.build())
            .setServiceZEnd(serviceZEndBldr.build())
            .build();
        LOG.info("End of PCDPA.buildPCRInput, succesfully built PCRI = {}", secondStepPcri);

        return secondStepPcri;
    }

    /**
     * Checks impairments for a specific path, direction, and impairment type.
     *
     * @param kpathOrder the path order index
     * @param cu the catalog utility
     * @param direction the impairment check direction (ATOZ/ZTOA)
     * @param impType the impairment type specifying whether the impairments shall be computed only over the OpenROADM
     *                (OR -> used to prune paths) or all domains (Total -> use for final E2E impirments calculation.
     * @return the impairment margin value
     */
    @SuppressWarnings("fallthrough")
    @SuppressFBWarnings(
        value = "SF_SWITCH_FALLTHROUGH",
        justification = "intentional fallthrough")
    private double checkImpairments(Integer kpathOrder, CatalogUtils cu,
        PceCrossDomainPathAggregator.Direction direction, PceCrossDomainPathAggregator.ImpairementType impType) {
        double introducedCd = 0.0;
        double introducedPdl2 = 0.0;
        double introducedPmd2 = 0.0;
        double onsrLin = 0.0;
        String operationalMode = "";

        if (direction.equals(PceCrossDomainPathAggregator.Direction.ATOZ)) {
            switch (impType) {
                case Total:
                    for (Map.Entry<Integer, AToZImpairmentsBuilder> entryN :
                        tapiAtoZSubPathImpairments.get(kpathOrder).entrySet()) {
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedCd() != null) {
                            introducedCd += entryN.getValue().getAccumulatedCd().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPdl2() != null) {
                            introducedPdl2 += entryN.getValue().getAccumulatedPdl2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPmd2() != null) {
                            introducedPmd2 += entryN.getValue().getAccumulatedPmd2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getOsnrContribution() != null) {
                            onsrLin += Math.pow(10,
                                (entryN.getValue().getOsnrContribution().getValue().doubleValue() * -1.0 / 10));
                        }
                        String opMode = entryN.getValue().getXponderOperationalMode();
                        if (opMode != null && !opMode.isBlank()) {
                            operationalMode = opMode;
                        }
                    }
                    // No brake, in case of Total impairment calculation, also go through OR after it has calculated
                    // TAPI Impairments.
                case OR:
                    for (Map.Entry<Integer, AToZImpairmentsBuilder> entryN :
                        openRoadmAtoZSubPathImpairments.get(kpathOrder).entrySet()) {
                        LOG.info("Check Impairments OR for k = {}, Subpath impairments = {}",
                            kpathOrder, openRoadmAtoZSubPathImpairments.get(kpathOrder));
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedCd() != null) {
                            introducedCd += entryN.getValue().getAccumulatedCd().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPdl2() != null) {
                            introducedPdl2 += entryN.getValue().getAccumulatedPdl2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPmd2() != null) {
                            introducedPmd2 += entryN.getValue().getAccumulatedPmd2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getOsnrContribution() != null) {
                            onsrLin += Math.pow(10,
                                (entryN.getValue().getOsnrContribution().getValue().doubleValue() * -1.0 / 10));
                        }
                        String opMode = entryN.getValue().getXponderOperationalMode();
                        if (opMode != null && !opMode.isBlank()) {
                            operationalMode = opMode;
                        }
                    }
                    break;
                default:
                    break;
            }
        } else {
            switch (impType) {
                case Total:
                    for (Map.Entry<Integer, ZToAImpairmentsBuilder> entryN :
                        tapiZtoASubPathImpairments.get(kpathOrder).entrySet()) {
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedCd() != null) {
                            introducedCd += entryN.getValue().getAccumulatedCd().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPdl2() != null) {
                            introducedPdl2 += entryN.getValue().getAccumulatedPdl2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPmd2() != null) {
                            introducedPmd2 += entryN.getValue().getAccumulatedPmd2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getOsnrContribution() != null) {
                            onsrLin += Math.pow(10,
                                (entryN.getValue().getOsnrContribution().getValue().doubleValue() * -1.0 / 10));
                        }
                        String opMode = entryN.getValue().getXponderOperationalMode();
                        if (opMode != null && !opMode.isBlank()) {
                            operationalMode = opMode;
                        }
                    }
                    // No brake, in case of Total impairment calculation, also go through OR after it has calculated
                    // TAPI Impairments.
                case OR:
                    for (Map.Entry<Integer, ZToAImpairmentsBuilder> entryN :
                        openRoadmZtoASubPathImpairments.get(kpathOrder).entrySet()) {
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedCd() != null) {
                            introducedCd += entryN.getValue().getAccumulatedCd().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPdl2() != null) {
                            introducedPdl2 += entryN.getValue().getAccumulatedPdl2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getAccumulatedPmd2() != null) {
                            introducedPmd2 += entryN.getValue().getAccumulatedPmd2().doubleValue();
                        }
                        if (entryN.getValue() != null && entryN.getValue().getOsnrContribution() != null) {
                            onsrLin += Math.pow(10,
                                (entryN.getValue().getOsnrContribution().getValue().doubleValue() * -1.0 / 10));
                        }
                        String opMode = entryN.getValue().getXponderOperationalMode();
                        if (opMode != null && !opMode.isBlank()) {
                            operationalMode = opMode;
                        }
                    }
                default:
                    break;
            }
        }
        // All OpenROADM sub-paths have been scanned, check whether impairments already exceed tolerable level
        LOG.info("CheckImpairments OR for k = {}, dir {}; Opmode = {}; CD = {}; PMD2 = {}; PDL2 = {}; ONSRlin = {};",
            kpathOrder, direction, operationalMode, introducedCd, Math.sqrt(introducedPmd2),
            Math.sqrt(introducedPdl2), onsrLin);
        if (operationalMode.isBlank()) {
            return -1.0;
        }
        double calcOnsrdB = getOsnrDbfromOnsrLin(onsrLin);
        double margin = cu.getPceRxTspParameters(operationalMode, introducedCd, Math.sqrt(introducedPmd2),
            Math.sqrt(introducedPdl2), calcOnsrdB);
        return margin;
    }

    /**
     * Calculates the impairment margin for the end-to-end path.
     *
     * @param korder the path order index
     * @param cu the catalog utility
     * @return the impairment margin value (minimum between margin calculated for AtoZ and ZtoA path :
     *                                       > 0 if the path is valid, -1 if the path is not valid)
     */
    private double calculateE2Emargin(int korder, CatalogUtils cu) {
        double margin1 = checkImpairments(korder, cu,
            PceCrossDomainPathAggregator.Direction.ATOZ, PceCrossDomainPathAggregator.ImpairementType.Total);
        double margin2 = checkImpairments(korder, cu,
            PceCrossDomainPathAggregator.Direction.ZTOA, PceCrossDomainPathAggregator.ImpairementType.Total);
        if (margin1 >= 0 && margin2 >= 0) {
            return Math.min(margin1, margin2);
        } else {
            return -1.0;
        }
    }

    /**
     * Builds a OLS Service Create input Builder from the path computation request input.
     * Uses the PathComputationRequestInput used to exercise the Path computation in the second step of Cross-domain
     * hybrid path computation.
     *
     * @param pcrinput The PathComputationRequestInput used to exercise the Path computation in the second step of
     *                  Cross-domain hybrid path computation
     * @return the constructed {@link OlsServiceCreateInputBuilder} or null if construction fails
     */
    public OlsServiceCreateInputBuilder buildOlsServiceCreateInputBldr(PathComputationRequestInput pcrinput) {
        ServiceAEnd servAend = pcrinput.getServiceAEnd();
        if (servAend == null) {
            LOG.error("PCDPA, build serviceCreateInput, serviceAend null");
            return null;
        }
        var txdirBldr = new org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530
            .service.endpoint.TxDirectionBuilder()
            .setIndex(Uint8.ZERO)
            .setPort(servAend.getTxDirection().getPort());
        var rxdirBldr = new org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530
            .service.endpoint.RxDirectionBuilder()
            .setIndex(Uint8.ZERO)
            .setPort(servAend.getRxDirection().getPort());
        Map<TxDirectionKey,TxDirection> txMap = new HashMap<>();
        txMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr.build());
        Map<RxDirectionKey,RxDirection> rxMap = new HashMap<>();
        rxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr.build());
        String nodeAid = servAend.getNodeId().contains("PHOTONIC_MEDIA")
            ? servAend.getNodeId().substring(0, servAend.getNodeId().length() - 15)
            : servAend.getNodeId();

        var servAendBldr = new org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910
            .second.step.hybrid.pc.result.ols.service.create.input.ServiceAEndBuilder()
            .setSourceRxTpId(pcri.getServiceAEnd().getRxDirection().getLogicalConnectionPoint())
            .setSourceTxTpId(pcri.getServiceAEnd().getTxDirection().getLogicalConnectionPoint())
            .setTxDirection(txMap)
            .setRxDirection(rxMap)
            .setServiceFormat(servAend.getServiceFormat())
            .setServiceRate(servAend.getServiceRate())
            .setOduServiceRate(servAend.getOduServiceRate())
            .setOtuServiceRate(servAend.getOtuServiceRate())
            .setOtherServiceFormatAndRate(servAend.getOtherServiceFormatAndRate())
            .setClli(servAend.getClli())
            .setNodeId(new NodeIdType(nodeAid));
        LOG.info("PCDPA, build serviceCreateInput, serviceAend = {}", servAendBldr.build());

        ServiceZEnd servZend = pcrinput.getServiceZEnd();
        if (servZend == null) {
            LOG.error("PCDPA, build serviceCreateInput, serviceAend null");
            return null;
        }
        txdirBldr
            .setIndex(Uint8.ZERO)
            .setPort(servZend.getTxDirection().getPort());
        rxdirBldr
            .setIndex(Uint8.ZERO)
            .setPort(servZend.getRxDirection().getPort());
        txMap = new HashMap<>();
        txMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr.build());
        rxMap = new HashMap<>();
        rxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr.build());
        String nodeZid = servZend.getNodeId().contains("PHOTONIC_MEDIA")
                ? servZend.getNodeId().substring(0, servZend.getNodeId().length() - 15)
                : servZend.getNodeId();
        var servZendBldr = new org.opendaylight.yang.gen.v1.http.org.opendaylight.transportpce.pce.rev260910
            .second.step.hybrid.pc.result.ols.service.create.input.ServiceZEndBuilder()
            .setSourceRxTpId(pcri.getServiceZEnd().getRxDirection().getLogicalConnectionPoint())
            .setSourceTxTpId(pcri.getServiceZEnd().getTxDirection().getLogicalConnectionPoint())
            .setTxDirection(txMap)
            .setRxDirection(rxMap)
            .setServiceFormat(servZend.getServiceFormat())
            .setServiceRate(servZend.getServiceRate())
            .setOduServiceRate(servZend.getOduServiceRate())
            .setOtuServiceRate(servZend.getOtuServiceRate())
            .setOtherServiceFormatAndRate(servZend.getOtherServiceFormatAndRate())
            .setClli(servZend.getClli())
            .setNodeId(new NodeIdType(nodeZid));
        LOG.info("PCDPA, build serviceCreateInput, serviceZend = {}", servZendBldr.build());

        OlsServiceCreateInputBuilder olsSciBldr = new OlsServiceCreateInputBuilder()
            .setCustomer(pcrinput.getCustomerName())
            .setRoutingMetric(pcrinput.getRoutingMetric())
            .setServiceName(pcrinput.getServiceName())
            .setSdncRequestHeader(new SdncRequestHeaderBuilder().setRequestId("999").build())
            .setServiceAEnd(servAendBldr.build())
            .setServiceZEnd(servZendBldr.build())
            .setHardConstraints(null);

        this.olssciBldr = olsSciBldr;
        return olsSciBldr;
    }

    /**
     * Builds a Map(Integer, ServiceInput) from initial PathComputationRequestInput and the SubGraphPathMap.
     * The Map is used to store the sub-service of Cross-domain Service into the DataStore.
     * SubGraphPathMap contains information on sub-services including their intermediate GraphPath.
     *
     * @param korder the path order index
     * @param pcrinput is the initial PathComputationRequestInput
     * @return a Map of ServiceCreateInput or null if construction fails
     */
    public Map<Integer, ServiceCreateInput> buildServiceInputMap(int korder, PathComputationRequestInput pcrinput) {
        if (subGraphPathMap.get(korder) == null || subGraphPathMap.get(korder).isEmpty()) {
            LOG.error("IN PCDPA, Map of SubgraphPath is null or empty");
            return null;
        }
        Map<Integer, SubGraphPath> orSubgraphPathMap = subGraphPathMap.get(korder).entrySet()
            .stream().filter(entry -> entry.getValue().domainType().equals(DomainTypeEnum.Openroadm))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        if (orSubgraphPathMap.isEmpty()) {
            LOG.error("IN PCDPA, No OpenRoadm subdomains found");
            return null;
        }
        ServiceAEnd servAend = pcrinput.getServiceAEnd();
        if (servAend == null) {
            LOG.error("PCDPA, buildServiceCreateInput, serviceAend null");
            return null;
        }
        ServiceZEnd servZend = pcrinput.getServiceZEnd();
        if (servZend == null) {
            LOG.error("PCDPA, buildServiceCreateInput, serviceAend null");
            return null;
        }
        var txdirBldr = new org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530
            .service.endpoint.TxDirectionBuilder()
            .setIndex(Uint8.ZERO);
        var rxdirBldr = new org.opendaylight.yang.gen.v1.http.org.openroadm.common.service.types.rev250530
            .service.endpoint.RxDirectionBuilder()
            .setIndex(Uint8.ZERO);
        int npathorder = 0;
        int domainNumber = subGraphPathMap.size();
        Map<Integer, ServiceCreateInput> inputMap = new HashMap<>();
        // for (Map.Entry<Integer, SubGraphPath> sgpEntry : orSubgraphPathMap.entrySet()) {
        for (Map.Entry<Integer, SubGraphPath> sgpEntry : subGraphPathMap.get(korder).entrySet()) {

            SubGraphPath subGraphPath = sgpEntry.getValue();
            if (subGraphPath == null || subGraphPath.edgeList() == null) {
                LOG.error("CD-DEBUG:In PCDPA, subGraphPath doesn't include any path for OR domain");
                return null;
            }
            if (subGraphPath.edgeList().isEmpty() && (subGraphPath.precedingEdge() == null
                    || subGraphPath.succeedingEdge() == null)) {
                LOG.error("CD-DEBUG:PCDPA, for 1 OR domain SGP has empty EdgeList & no preceding/succeeding Edge");
                return null;
            }
            String firstTpId = "";
            String firstNodeId = "";
            String firstClliId = "";
            firstTpId = subGraphPath.edgeList().get(0).link().getSourceTP();
            firstNodeId = subGraphPath.edgeList().get(0).link().getSourceId();
            firstClliId = subGraphPath.edgeList().get(0).link().getsourceCLLI() != null
                ? subGraphPath.edgeList().get(0).link().getsourceCLLI()
                : subGraphPath.edgeList().get(0).link().getsourceNetworkSupNodeId();
            Map<TxDirectionKey,TxDirection> atxMap = new HashMap<>();
            Map<RxDirectionKey,RxDirection> arxMap = new HashMap<>();
            if (subGraphPath.precedingEdge() == null) {
                atxMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr
                    .setPort(servAend.getTxDirection().getPort() != null
                        ? servAend.getTxDirection().getPort()
                        : new PortBuilder().setPortName(servAend.getTxDirection().getLogicalConnectionPoint()).build())
                    .build());
                arxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr
                    .setPort(servAend.getRxDirection().getPort() != null
                        ? servAend.getRxDirection().getPort()
                        : new PortBuilder().setPortName(servAend.getRxDirection().getLogicalConnectionPoint()).build())
                    .build());
            } else {
                atxMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr.setPort(new PortBuilder()
                        .setPortName(firstTpId)
                        .setPortDeviceName(firstNodeId)
                        .build())
                    .build());
                arxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr.setPort(new PortBuilder()
                        .setPortName(firstTpId)
                        .setPortDeviceName(firstNodeId)
                        .build())
                    .build());
            }
            String lastTpId = "";
            String lastNodeId = "";
            String lastClliId = "";
            lastTpId = subGraphPath.edgeList().get(subGraphPath.edgeList().size() - 1).link().getDestTP();
            lastNodeId = subGraphPath.edgeList().get(subGraphPath.edgeList().size() - 1).link().getDestId();
            lastClliId = subGraphPath.edgeList().get(subGraphPath.edgeList().size() - 1).link().getdestCLLI() != null
                ? subGraphPath.edgeList().get(subGraphPath.edgeList().size() - 1).link().getdestCLLI()
                : subGraphPath.edgeList().get(subGraphPath.edgeList().size() - 1).link().getdestNetworkSupNodeId();
            Map<TxDirectionKey,TxDirection> ztxMap = new HashMap<>();
            Map<RxDirectionKey,RxDirection> zrxMap = new HashMap<>();
            if (subGraphPath.succeedingEdge() == null) {
                ztxMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr
                    .setPort(servZend.getTxDirection().getPort() != null
                        ? servZend.getTxDirection().getPort()
                        : new PortBuilder().setPortName(servZend.getTxDirection().getLogicalConnectionPoint()).build())
                    .build());
                zrxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr
                    .setPort(servZend.getRxDirection().getPort() != null
                        ? servZend.getRxDirection().getPort()
                        : new PortBuilder().setPortName(servZend.getRxDirection().getLogicalConnectionPoint()).build())
                    .build());
            } else {
                ztxMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr.setPort(new PortBuilder()
                        .setPortName(lastTpId)
                        .setPortDeviceName(lastNodeId)
                        .build())
                    .build());
                zrxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr.setPort(new PortBuilder()
                        .setPortName(lastTpId)
                        .setPortDeviceName(lastNodeId)
                        .build())
                    .build());
            }
            if (firstTpId == null || lastTpId == null) {
                LOG.error("In PCDPA, fail to find TpIds of OR Path's ends for sub-path n = {} of korder {}",
                    npathorder, korder);
                return null;
            }
            if (sgpEntry.getValue().domainType().equals(DomainTypeEnum.TapiSbi)) {
                //Builds needed correction to go back to partially disagregated topology
                // WARN : use in a first step the node Name of the disaggregated node if no supporting Node
                NodeId firstNodeUuid = new NodeId(getUuidFromInput(firstNodeId).getValue());
                NodeId lastNodeUuid = new NodeId(getUuidFromInput(lastNodeId).getValue());
                if (allpceNodes.get(firstNodeUuid) == null || allpceNodes.get(lastNodeUuid) == null) {
                    LOG.error("Unable to compute Service Input Map because {} and {} are not found in AllPceNodes",
                        firstNodeUuid, lastNodeUuid);
                    return null;
                }
                firstClliId =
                    allpceNodes.get(firstNodeUuid).getSupNetworkNodeId() != null
                        && !allpceNodes.get(firstNodeUuid).getSupNetworkNodeId().isBlank()
                    ? allpceNodes.get(firstNodeUuid).getSupNetworkNodeId()
                    : allpceNodes.get(firstNodeUuid).getNodeId().getValue();
                lastClliId =
                    allpceNodes.get(lastNodeUuid).getSupNetworkNodeId() != null
                        && !allpceNodes.get(lastNodeUuid).getSupNetworkNodeId().isBlank()
                    ? allpceNodes.get(lastNodeUuid).getSupNetworkNodeId()
                    : allpceNodes.get(lastNodeUuid).getNodeId().getValue();
                firstNodeId = "aa" + allpceNodes.get(firstNodeUuid).getParentNodeUuid().getValue();
                lastNodeId = "aa" + allpceNodes.get(lastNodeUuid).getParentNodeUuid().getValue();
                // Corrections to move from disagregated to aggregated nodes also required on a/z Tx/Rx maps
                atxMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr.setPort(new PortBuilder()
                        .setPortName(atxMap.get(new TxDirectionKey(Uint8.ZERO)).getPort().getPortName())
                        .setPortDeviceName(allpceNodes.get(firstNodeUuid).getParentNodeUuid().getValue())
                        .build())
                    .build());
                arxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr.setPort(new PortBuilder()
                        .setPortName(arxMap.get(new RxDirectionKey(Uint8.ZERO)).getPort().getPortName())
                        .setPortDeviceName(allpceNodes.get(firstNodeUuid).getParentNodeUuid().getValue())
                        .build())
                    .build());
                ztxMap.put(new TxDirectionKey(Uint8.ZERO), txdirBldr.setPort(new PortBuilder()
                        .setPortName(ztxMap.get(new TxDirectionKey(Uint8.ZERO)).getPort().getPortName())
                        .setPortDeviceName(allpceNodes.get(lastNodeUuid).getParentNodeUuid().getValue())
                        .build())
                    .build());
                zrxMap.put(new RxDirectionKey(Uint8.ZERO), rxdirBldr.setPort(new PortBuilder()
                        .setPortName(zrxMap.get(new RxDirectionKey(Uint8.ZERO)).getPort().getPortName())
                        .setPortDeviceName(allpceNodes.get(lastNodeUuid).getParentNodeUuid().getValue())
                        .build())
                    .build());
            }

            var servAendBldr = new org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530
                    .service.create.input.ServiceAEndBuilder()
                .setClli(firstClliId == null ? "some Clli" : firstClliId)
                .setNodeId(new NodeIdType(firstNodeId))
                .setTxDirection(atxMap)
                .setRxDirection(arxMap)
                .setServiceFormat(servAend.getServiceFormat())
                .setServiceRate(servAend.getServiceRate())
                .setOduServiceRate(servAend.getOduServiceRate())
                .setOtuServiceRate(servAend.getOtuServiceRate())
                .setOtherServiceFormatAndRate(servAend.getOtherServiceFormatAndRate());
            var servZendBldr = new org.opendaylight.yang.gen.v1.http.org.openroadm.service.rev250530
                    .service.create.input.ServiceZEndBuilder()
                .setClli(lastClliId == null ? "some Clli" : lastClliId)
                .setNodeId(new NodeIdType(lastNodeId))
                .setTxDirection(ztxMap)
                .setRxDirection(zrxMap)
                .setServiceFormat(servAend.getServiceFormat())
                .setServiceRate(servAend.getServiceRate())
                .setOduServiceRate(servAend.getOduServiceRate())
                .setOtuServiceRate(servAend.getOtuServiceRate())
                .setOtherServiceFormatAndRate(servAend.getOtherServiceFormatAndRate());

            String serviceName = pcrinput.getServiceName() + SUFFIXSERVICENAME + subGraphPath.cdServiceOrder();

            ServiceCreateInput input = new ServiceCreateInputBuilder()
                .setServiceName(serviceName)
                .setCustomer(pcrinput.getCustomerName())
                .setRoutingMetric(pcrinput.getRoutingMetric())
                .setSdncRequestHeader(new SdncRequestHeaderBuilder()
                    .setRequestId(pcrinput.getServiceHandlerHeader().getRequestId()).build())
                .setServiceAEnd(servAendBldr.build())
                .setServiceZEnd(servZendBldr.build())
                .setConnectionType((npathorder > 0 && npathorder < domainNumber - 1)
                    ? ConnectionType.RoadmLine
                    : this.connectionType)
                .setHardConstraints(null)
                .build();

            inputMap.put(subGraphPath.cdServiceOrder(), input);

        }
        setInputMap(inputMap);
        return inputMap;
    }

    /**
     * Transcript in AToZDirection nodeIds resulting from dis-aggregation to nodeIds of the initial topology nodes.
     * As in the TAPI domain, path computation is performed on dis-aggregated ROADM nodes, final path description needs
     * to point to topological nodes rather than dis-aggregated nodes which only have a signification in the PCE graph.
     * Virtual TpIds created (CTP/CPs) remains as they are even if they do not exist in topology
     *
     * @param atoz the AToZDirection as computed by the PCE
     * @param allpcenodes is map of PceNode that is used to retrieve initial node Ids/Uuids
     * @return a AToZDirection where node Ids have been corrected to comply with nodes in the TAPI topology
     */
    public AToZDirection transcriptAToZPathDescription(AToZDirection atoz, Map<NodeId, PceNode> allpcenodes) {
        LOG.info("Call PCDPA.transcriptAtoZ, the convert nodeIds ");
        this.allpceNodes = allpcenodes;
        Map<AToZKey, AToZ> atoZMap = new HashMap<>();
        List<String> nodeList = new ArrayList<>();
        for (Map.Entry<AToZKey, AToZ> entry : atoz.getAToZ().entrySet()) {
            atoZMap.put(entry.getKey(), entry.getValue());
            String newnodeId = "";
            if (entry.getValue().getResource() != null && entry.getValue().getResource().getResource() != null) {
                if (entry.getValue().getResource().getResource() instanceof Node) {
                    Node node = (Node) entry.getValue().getResource().getResource();
                    if (allpcenodes.get(new NodeId(node.getNodeId())) != null
                            && allpcenodes.get(new NodeId(node.getNodeId())).getParentNodeUuid() != null) {
                        newnodeId = allpcenodes.get(new NodeId(node.getNodeId())).getParentNodeUuid().getValue();
                    } else if (allpcenodes.get(new NodeId(node.getNodeId())) != null
                            && allpcenodes.get(new NodeId(node.getNodeId())).getSupNetworkNodeId() != null) {
                        newnodeId = getUuidFromInput(
                            allpcenodes.get(new NodeId(node.getNodeId())).getSupNetworkNodeId()).getValue();
                    } else {
                        newnodeId = node.getNodeId();
                    }
                    node = new NodeBuilder().setNodeId(newnodeId).build();
                    Resource resource = new ResourceBuilder().setResource(node).setState(State.InService).build();
                    AToZ az = new AToZBuilder().setId(newnodeId).withKey(entry.getKey()).setResource(resource).build();
                    atoZMap.put(az.key(), az);
                    nodeList.add(newnodeId);
                } else if (entry.getValue().getResource().getResource() instanceof org.opendaylight.yang.gen.v1.http
                            .org.transportpce.b.c._interface.pathdescription.rev260422
                        .pce.resource.resource.resource.TerminationPoint) {
                    var tpoint = (org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription
                            .rev260422.pce.resource.resource.resource.TerminationPoint)
                        entry.getValue().getResource().getResource();
                    if (allpcenodes.get(new NodeId(tpoint.getTpNodeId())) != null
                            && allpcenodes.get(new NodeId(tpoint.getTpNodeId()))
                            .getParentNodeUuid() != null) {
                        newnodeId = allpcenodes.get(new NodeId(tpoint.getTpNodeId())).getParentNodeUuid().getValue();
                    } else if (allpcenodes.get(new NodeId(tpoint.getTpNodeId())) != null
                            && allpcenodes.get(new NodeId(tpoint.getTpNodeId())).getSupNetworkNodeId() != null) {
                        newnodeId = getUuidFromInput(
                            allpcenodes.get(new NodeId(tpoint.getTpNodeId())).getSupNetworkNodeId()).getValue();
                    } else {
                        newnodeId = tpoint.getTpNodeId();
                    }
                    var newtpoint = new org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface
                            .pathdescription.rev260422.pce.resource.resource.resource.TerminationPointBuilder()
                        .setTpNodeId(newnodeId)
                        .setTpId(tpoint.getTpId()).build();
                    Resource resource = new ResourceBuilder().setResource(newtpoint).setState(State.InService).build();
                    AToZ az = new AToZBuilder().setId(tpoint.getTpId()).withKey(entry.getKey())
                        .setResource(resource).build();
                    atoZMap.put(az.key(), az);
                    nodeList.add(newnodeId);
                } else {
                    atoZMap.put(entry.getKey(), entry.getValue());
                }

            }
        }
        LOG.info("In PCDPA.transcriptAtoZ, the converted nodeIds are : {}", nodeList);
        return new AToZDirectionBuilder(atoz).setAToZ(atoZMap).build();
    }

    /**
     * Transcript in ZToADirection nodeIds resulting from dis-aggregation to nodeIds of the initial topology nodes.
     * As in the TAPI domain, path computation is performed on dis-aggregated ROADM nodes, final path description needs
     * to point to topological nodes rather than dis-aggregated nodes which only have a signification in the PCE graph.
     * Virtual TpIds created (CTP/CPs) remains as they are even if they do not exist in topology
     *
     * @param ztoa the ZToADirection as computed by the PCE
     * @param allpcenodes is map of PceNode that is used to retrieve initial node Ids/Uuids
     * @return a AToZDirection where node Ids have been corrected to comply with nodes in the TAPI topology
     */
    public ZToADirection transcriptZToAPathDescription(ZToADirection ztoa, Map<NodeId, PceNode> allpcenodes) {
        LOG.info("Call PCDPA.transcriptAtoZ, the convert nodeIds ");
        Map<ZToAKey, ZToA> ztoAMap = new HashMap<>();
        List<String> nodeList = new ArrayList<>();
        for (Map.Entry<ZToAKey, ZToA> entry : ztoa.getZToA().entrySet()) {
            //ztoAMap.put(entry.getKey(), entry.getValue());
            String newnodeId = "";
            if (entry.getValue().getResource() != null && entry.getValue().getResource().getResource() != null) {
                if (entry.getValue().getResource().getResource() instanceof Node) {
                    Node node = (Node) entry.getValue().getResource().getResource();
                    if (allpcenodes.get(new NodeId(node.getNodeId())) != null
                            && allpcenodes.get(new NodeId(node.getNodeId())).getParentNodeUuid() != null) {
                        newnodeId = allpcenodes.get(new NodeId(node.getNodeId())).getParentNodeUuid().getValue();
                    } else if (allpcenodes.get(new NodeId(node.getNodeId())) != null
                            && allpcenodes.get(new NodeId(node.getNodeId())).getSupNetworkNodeId() != null) {
                        newnodeId = getUuidFromInput(
                            allpcenodes.get(new NodeId(node.getNodeId())).getSupNetworkNodeId()).getValue();
                    } else {
                        newnodeId = node.getNodeId();
                    }
                    node = new NodeBuilder().setNodeId(newnodeId).build();
                    Resource resource = new ResourceBuilder().setResource(node).setState(State.InService).build();
                    ZToA za = new ZToABuilder().setId(newnodeId).withKey(entry.getKey()).setResource(resource).build();
                    ztoAMap.put(za.key(), za);
                    nodeList.add(newnodeId);
                } else if (entry.getValue().getResource().getResource() instanceof org.opendaylight.yang.gen.v1.http
                        .org.transportpce.b.c._interface.pathdescription.rev260422
                        .pce.resource.resource.resource.TerminationPoint) {
                    var tpoint = (org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface.pathdescription
                            .rev260422.pce.resource.resource.resource.TerminationPoint)
                        entry.getValue().getResource().getResource();
                    if (allpcenodes.get(new NodeId(tpoint.getTpNodeId())) != null
                            && allpcenodes.get(new NodeId(tpoint.getTpNodeId()))
                            .getParentNodeUuid() != null) {
                        newnodeId = allpcenodes.get(new NodeId(tpoint.getTpNodeId())).getParentNodeUuid().getValue();
                    } else if (allpcenodes.get(new NodeId(tpoint.getTpNodeId())) != null
                            && allpcenodes.get(new NodeId(tpoint.getTpNodeId())).getSupNetworkNodeId() != null) {
                        newnodeId = getUuidFromInput(
                            allpcenodes.get(new NodeId(tpoint.getTpNodeId())).getSupNetworkNodeId()).getValue();
                    } else {
                        newnodeId = tpoint.getTpNodeId();
                    }
                    var newtpoint = new org.opendaylight.yang.gen.v1.http.org.transportpce.b.c._interface
                            .pathdescription.rev260422.pce.resource.resource.resource.TerminationPointBuilder()
                        .setTpNodeId(newnodeId)
                        .setTpId(tpoint.getTpId()).build();
                    Resource resource = new ResourceBuilder().setResource(newtpoint).setState(State.InService).build();
                    ZToA za = new ZToABuilder().setId(tpoint.getTpId()).withKey(entry.getKey())
                        .setResource(resource).build();
                    ztoAMap.put(za.key(), za);
                    nodeList.add(newnodeId);
                } else {
                    ztoAMap.put(entry.getKey(), entry.getValue());
                }

            }
        }
        LOG.info("In PCDPA.transcriptZtoA, the converted nodeIds are : {}", nodeList);
        return new ZToADirectionBuilder(ztoa).setZToA(ztoAMap).build();
    }

    public void setPcri(PathComputationRequestInput pcri) {
        this.pcri = pcri;
    }

    public void setOpenRoadmAtoZSubPathImpairments(
        Map<Integer, Map<Integer, AToZImpairmentsBuilder>> orAtoZSubPathImp) {
        this.openRoadmAtoZSubPathImpairments.putAll(orAtoZSubPathImp);
    }

    public AggregatedPathDescriptionBuilder getAggregatedPathDescriptionBldr() {
        return this.aggPathDescription;
    }

    public void setOpenRoadmZtoASubPathImpairments(
        Map<Integer, Map<Integer, ZToAImpairmentsBuilder>> orZtoASubPathImp) {
        this.openRoadmZtoASubPathImpairments.putAll(orZtoASubPathImp);
    }

    public void setZtoAPathDescription(Map<Integer, Map<Integer, ZToADirection>> ztoaSubPathDesc) {
        this.ztoAPathDescription.putAll(ztoaSubPathDesc);
    }

    public void setAtoZPathDescription(Map<Integer, Map<Integer, AToZDirection>> atozSubPathDesc) {
        this.atoZPathDescription.putAll(atozSubPathDesc);
    }

    public void setTapiAtoZSubPathImpairments(
        Map<Integer, Map<Integer, AToZImpairmentsBuilder>> tapiAtoZSubPathImp) {
        this.tapiAtoZSubPathImpairments.putAll(tapiAtoZSubPathImp);
    }

    public void setTapiZtoASubPathImpairments(
        Map<Integer, Map<Integer, ZToAImpairmentsBuilder>> tapiZtoASubPathImp) {
        this.tapiZtoASubPathImpairments.putAll(tapiZtoASubPathImp);
    }

    public Map<Integer, Map<Integer, ZToADirection>> getZtoAPathDescription() {
        return this.ztoAPathDescription;
    }

    public Map<Integer, Map<Integer, AToZDirection>> getAtoZPathDescription() {
        return this.atoZPathDescription;
    }


    public Map<Integer, Map<Integer, AToZImpairmentsBuilder>> getAtoZSubPathImpairments() {
        return this.openRoadmAtoZSubPathImpairments;
    }

    public Map<Integer, Map<Integer, ZToAImpairmentsBuilder>> getZtoASubPathImpairments() {
        return this.openRoadmZtoASubPathImpairments;
    }

    public Map<Integer, Map<Integer, AToZImpairmentsBuilder>> getTapiAtoZSubPathImpairments() {
        return this.tapiAtoZSubPathImpairments;
    }

    public Map<Integer, Map<Integer, ZToAImpairmentsBuilder>> getTapiZtoASubPathImpairments() {
        return this.tapiZtoASubPathImpairments;
    }

    public int getKpathOrderMax() {
        return this.kpathorderMax;
    }

    public boolean getIsFirstStepHybrid() {
        return this.isFirstStepHybrid;
    }

    public void setIsFirstStepHybrid(boolean is1stStepHybrid) {
        this.isFirstStepHybrid = is1stStepHybrid;
    }

    public boolean getIsSecondStepHybrid() {
        return this.isSecondStepHybrid;
    }

    public void setInputMap(Map<Integer, ServiceCreateInput> inputMap) {
        this.servInputMap = inputMap;
    }

    public Map<Integer, ServiceCreateInput> getInputMap() {
        return this.servInputMap;
    }

    public void setIsSecondStepHybrid(boolean is2ndStepHybrid) {
        this.isSecondStepHybrid = is2ndStepHybrid;
    }

    public boolean getIsSecondStepSuccessfullyFinished() {
        return this.isSecondStepSuccessfullyFinished;
    }

    public void setConnectionType(ConnectionType connType) {
        this.connectionType = connType;
    }

    public ConnectionType getConnectionType() {
        return this.connectionType;
    }

    public void setIsSecondStepSuccessfullyFinished(boolean is2ndStepSuccess) {
        this.isSecondStepSuccessfullyFinished = is2ndStepSuccess;
    }

    public boolean hasSecondStepPCaborted() {
        return this.isSecondStepAborted;
    }

    public void setSecondStepPCtoAborted(boolean isaborted) {
        this.isSecondStepAborted = isaborted;
    }

    public boolean getIsTapiServiceSuccessfullyRendered() {
        return this.tapiServiceSuccessfullyRendered;
    }

    public void setIsTapiServiceSuccessfullyRendered(boolean isTapiServRendered) {
        this.tapiServiceSuccessfullyRendered = isTapiServRendered;
    }

    /**
     * Adds a list of path elements to the internal map for a specific path order.
     *
     * @param kpathOrder the path order index
     * @param pathElementList the list of path elements to add
     */
    public void addPathElementListToMap(Integer kpathOrder, List<PathElement> pathElementList) {
        this.pathElementMap.put(kpathOrder, pathElementList);
    }

    /**
     * Get the list of path elements in pathElementMap for a specific path order.
     *
     * @param kpathOrder the path order index
     * @return the corresponding list of path elements
     */
    public List<PathElement> getPathElementListK(Integer kpathOrder) {
        return this.pathElementMap.get(kpathOrder);
    }

    /**
     * Get the Service Create Input sci.
     *
     * @return the Service Create Input computed through buildServiceCreateInput, required for service creation
     *         in Data Store
     */
    public OlsServiceCreateInputBuilder getOlsServiceCreateInputBuilder() {
        return this.olssciBldr;
    }

    /**
     * Adds a subgraph path to the internal map with specified indexes.
     *
     * @param korder the path order index
     * @param norder the node order index
     * @param subGraphPath the subgraph path to add
     */
    public void addSubGraphPathToMap(int korder, int norder, SubGraphPath subGraphPath) {
        // Adds a Subgrapth to SubGraphMaps according to its indexes k and n
        Map<Integer, SubGraphPath> msubGraphPath = this.subGraphPathMap.get(korder);
        if (msubGraphPath == null || msubGraphPath.isEmpty()) {
            msubGraphPath = new HashMap<>();
        }
        msubGraphPath.put(norder, subGraphPath);
        this.subGraphPathMap.put(korder, msubGraphPath);
    }


    /**
     * Adds a Map of Cross Domain Service Path to Aggregated Path Description Builder aggPathDescription.
     *
     * @param cdspMap the MapCdServicePathDescription to be added to this.aggPathDescription.
     */
    public void addCdServiceMapToAggregatedPath(Map<CdServicePathDescriptionKey, CdServicePathDescription> cdspMap) {
        if (aggPathDescription.getCdServicePathDescription() == null) {
            Map<CdServicePathDescriptionKey, CdServicePathDescription> initialCdspMap = new HashMap<>();
            initialCdspMap.putAll(cdspMap);
            aggPathDescription.setCdServicePathDescription(initialCdspMap);
        } else {
            Map<CdServicePathDescriptionKey, CdServicePathDescription> initialCdspMap = aggPathDescription
                .getCdServicePathDescription();
            initialCdspMap.putAll(cdspMap);
            aggPathDescription.setCdServicePathDescription(initialCdspMap);
        }
    }


    /**
     * Retrieves a subgraph path from the map based on path and node order.
     *
     * @param korder the path order index
     * @param norder the node order index
     * @return the corresponding {@link SubGraphPath}
     * @throws NoSuchElementException if the path is not found
     */
    public SubGraphPath getSubGraphPathFromMap(int korder, int norder) {
        // retrieves the SubgraphPath according to its indexes k and n form subGraphPathMap
        try {
            return this.subGraphPathMap.entrySet().stream()
                .filter(map -> map.getKey() == korder).findAny().orElseThrow().getValue()
                .entrySet().stream().filter(map -> map.getKey() == norder).findAny().orElseThrow().getValue();
        } catch (NoSuchElementException e) {
            LOG.info("SubgraphMap does not contain valid SubGraphPath for k = {} and n = {}", korder, norder, e);
        }
        return null;
    }

    /**
     * Builds a UUID from a string, generating a new UUID from the String, if the string is not a valid UUID.
     *
     * @param inString the input string
     * @return the UUID object
     */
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
     * Retrieves the subgraph path map for a specific path order.
     *
     * @param korder the path order index
     * @return the map of sub-path indexes to subgraph paths
     */
    public Map<Integer, SubGraphPath> getkSubGraphPathMap(int korder) {
        // retrieves the SubgrapthMap according to its k index
        return this.subGraphPathMap.entrySet().stream()
            .filter(map -> map.getKey() == korder).findAny().orElseThrow().getValue();
    }

    /**
     * Retrieves the preceding edge for a given path and node order.
     *
     * @param korder the path order index
     * @param norder the sub-path order index
     * @return the preceding {@link PceGraphEdge} or null if none exists
     */
    public PceGraphEdge getPrecedingEdge(int korder, int norder) {
        PceGraphEdge precedingEdge = null;
        for (Map.Entry<Integer, Map<Integer, SubGraphPath>> entry : this.subGraphPathMap.entrySet()) {
            if (entry.getKey() == korder) {
                for (Map.Entry<Integer, SubGraphPath> sgentry : entry.getValue().entrySet()) {
                    if (sgentry.getKey() == norder) {
                        precedingEdge = sgentry.getValue().precedingEdge();
                    }
                }
            }
        }
        return precedingEdge;
    }

    /**
     * Converts an OSNR linear value to dB.
     *
     * @param osnrLin the OSNR linear value
     * @return the corresponding dB value
     */
    private double getOsnrDbfromOnsrLin(double osnrLin) {
        return 10 * Math.log10(1 / osnrLin);
    }

    /**
     * Retrieves the succeeding edge for a given path of K order and sub-path of N order.
     *
     * @param korder the path order index
     * @param norder the sub-path order index
     * @return the succeeding {@link PceGraphEdge} or null if none exists
     */
    public PceGraphEdge  getSucceedingEdge(int korder, int norder) {
        PceGraphEdge  succeedingEdge = null;
        for (Map.Entry<Integer, Map<Integer, SubGraphPath>> entry : this.subGraphPathMap.entrySet()) {
            if (entry.getKey() == korder) {
                for (Map.Entry<Integer, SubGraphPath> sgentry : entry.getValue().entrySet()) {
                    if (sgentry.getKey() == norder) {
                        succeedingEdge = sgentry.getValue().succeedingEdge();
                    }
                }
            }
        }
        return succeedingEdge;
    }

    /**
     * Resets the singleton instance, clearing all internal data.
     */
    public void resetInstance() {
        this.openRoadmAtoZSubPathImpairments = new HashMap<>();
        this.openRoadmZtoASubPathImpairments = new HashMap<>();
        this.tapiAtoZSubPathImpairments = new HashMap<>();
        this.tapiZtoASubPathImpairments = new HashMap<>();
        this.pathElementMap = new HashMap<>();
        this.subGraphPathMap = new HashMap<>();
        this.aggPathDescription = new AggregatedPathDescriptionBuilder();
    }
}
