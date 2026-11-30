#!/usr/bin/env python
##############################################################################
# Copyright (c) 2026 Orange, Inc. and others. All rights reserved.
#
# All rights reserved. This program and the accompanying materials
# are made available under the terms of the Apache License, Version 2.0
# which accompanies this distribution, and is available at
# http://www.apache.org/licenses/LICENSE-2.0
##############################################################################

import unittest
import time
import requests
# pylint: disable=wrong-import-order
import sys
sys.path.append('transportpce_tests/common/')
# pylint: disable=wrong-import-position
# pylint: disable=import-error
import test_utils  # nopep8
import test_utils_oc  # nopep8


class TestTransportPCETopology(unittest.TestCase):
    processes = None
    NODE_VERSION = 'oc560'
    NODE_ID = 'XPDR-OC560'
    TOPOLOGY_NODE_ID = NODE_ID + '-XPDR1'
    SIMULATOR = ('txpda', NODE_VERSION)
    TP_PAIRS = {
        'XPDR1-NETWORK1': ('XPONDER-NETWORK', 'XPDR1-CLIENT2'),
        'XPDR1-CLIENT2': ('XPONDER-CLIENT', 'XPDR1-NETWORK1'),
        'XPDR1-NETWORK3': ('XPONDER-NETWORK', 'XPDR1-CLIENT4'),
        'XPDR1-CLIENT4': ('XPONDER-CLIENT', 'XPDR1-NETWORK3'),
    }

    @classmethod
    def setUpClass(cls):
        cls.processes = test_utils.start_tpce()
        cls.processes = test_utils.start_sims([cls.SIMULATOR])

    @classmethod
    def tearDownClass(cls):
        test_utils_oc.del_metadata()
        if cls.processes:
            for process in cls.processes:
                test_utils.shutdown_process(process)
        test_utils.copy_karaf_log(cls.__name__)

    def setUp(self):
        time.sleep(2)

    def get_network(self, network_id):
        response = test_utils.get_ietf_network_request(network_id, 'config')
        self.assertEqual(response['status_code'], requests.codes.ok)
        self.assertEqual(len(response['network']), 1)
        return response['network'][0]

    def get_node(self, network_id, node_id):
        network = self.get_network(network_id)
        nodes = [node for node in network.get('node', []) if node['node-id'] == node_id]
        self.assertEqual(len(nodes), 1, f'{node_id} not found exactly once in {network_id}')
        return nodes[0]

    def check_termination_points(self, node, otn=False):
        points = node['ietf-network-topology:termination-point']
        points_by_id = {point['tp-id']: point for point in points}
        self.assertEqual(len(points_by_id), len(points))
        self.assertEqual(set(points_by_id), set(self.TP_PAIRS))
        for tp_id, (tp_type, peer) in self.TP_PAIRS.items():
            with self.subTest(tp_id=tp_id):
                point = points_by_id[tp_id]
                self.assertEqual(point['org-openroadm-common-network:tp-type'], tp_type)
                self.assertEqual(
                    point['org-openroadm-common-network:associated-connection-map-tp'], [peer])
                if otn and tp_type == 'XPONDER-NETWORK':
                    self.assertIn({
                        'network-ref': 'openroadm-topology',
                        'node-ref': self.TOPOLOGY_NODE_ID,
                        'tp-ref': tp_id,
                    }, point['supporting-termination-point'])
                if otn:
                    capability = ('org-openroadm-port-types:if-800GE' if tp_type == 'XPONDER-CLIENT'
                                  else 'org-openroadm-port-types:if-otsi-flexo-flexogroup')
                    interfaces = point['org-openroadm-otn-network-topology:tp-supported-interfaces']
                    self.assertIn(capability, [entry['if-cap-type']
                                               for entry in interfaces['supported-interface-capability']])

    def test_01_metadata_insertion(self):
        response = test_utils_oc.metadata_input_oc560()
        self.assertEqual(response.status_code, requests.codes.created,
                         test_utils.CODE_SHOULD_BE_201)

    def test_02_catalog_insertion(self):
        response = test_utils_oc.catalog_input_oc560()
        self.assertEqual(response.status_code, requests.codes.ok,
                         test_utils.CODE_SHOULD_BE_200)

    def test_03_connect_txpda(self):
        response = test_utils.mount_device(self.NODE_ID, self.SIMULATOR)
        self.assertEqual(response.status_code, requests.codes.created,
                         test_utils.CODE_SHOULD_BE_201)
        time.sleep(3)

        response = test_utils.check_device_connection(self.NODE_ID)
        self.assertEqual(response['status_code'], requests.codes.ok)
        self.assertEqual(response['connection-status'], 'connected')

        # check also portmapping
        response = test_utils.get_portmapping()
        self.assertEqual(response['status_code'], requests.codes.ok)
        nodes = response['portmapping']['transportpce-portmapping:network']['nodes']
        self.assertIn(self.NODE_ID, [node['node-id'] for node in nodes])

    def test_04_getClliNetwork(self):
        node = self.get_node('clli-network', '1')
        self.assertEqual(node['org-openroadm-clli-network:clli'], '1')

    def test_05_getOpenRoadmNetwork(self):
        node = self.get_node('openroadm-network', self.NODE_ID)
        self.assertIn({'network-ref': 'clli-network', 'node-ref': '1'}, node['supporting-node'])
        self.assertEqual(node['org-openroadm-common-network:node-type'], 'XPONDER')
        self.assertEqual(node['org-openroadm-network:model'], 'chassis-1')
        self.assertEqual(node['org-openroadm-network:ip'], '127.0.0.1')

    def test_06_getOpenRoadmTopology(self):
        network = self.get_network('openroadm-topology')
        self.assertNotIn('ietf-network-topology:link', network)
        node = self.get_node('openroadm-topology', self.TOPOLOGY_NODE_ID)
        self.assertEqual(node['org-openroadm-common-network:node-type'], 'XPONDER')
        self.assertIn({'network-ref': 'openroadm-network', 'node-ref': self.NODE_ID}, node['supporting-node'])
        self.assertIn({'network-ref': 'clli-network', 'node-ref': '1'}, node['supporting-node'])
        self.check_termination_points(node)

    def test_07_getOtnTopology(self):
        network = self.get_network('otn-topology')
        self.assertNotIn('ietf-network-topology:link', network)
        node = self.get_node('otn-topology', self.TOPOLOGY_NODE_ID)
        self.assertEqual(node['org-openroadm-common-network:node-type'], 'TPDR')
        self.assertIn({'network-ref': 'openroadm-network', 'node-ref': self.NODE_ID}, node['supporting-node'])
        self.assertIn({'network-ref': 'openroadm-topology', 'node-ref': self.TOPOLOGY_NODE_ID},
                      node['supporting-node'])
        self.assertIn({'network-ref': 'clli-network', 'node-ref': '1'}, node['supporting-node'])
        self.assertEqual(node['org-openroadm-otn-network-topology:xpdr-attributes']['xpdr-number'], 1)
        self.check_termination_points(node, otn=True)

    def test_08_disconnect_txpda(self):
        response = test_utils.unmount_device(self.NODE_ID)
        self.assertIn(response.status_code, (requests.codes.ok, requests.codes.no_content))

    def test_09_getClliNetworkAfterDisconnect(self):
        node = self.get_node('clli-network', '1')
        self.assertEqual(node['org-openroadm-clli-network:clli'], '1')

    def test_10_getOpenRoadmNetworkAfterDisconnect(self):
        self.assertNotIn('node', self.get_network('openroadm-network'))

    def test_11_getOpenRoadmTopologyAfterDisconnect(self):
        self.assertNotIn('node', self.get_network('openroadm-topology'))

    def test_12_getOtnTopologyAfterDisconnect(self):
        self.assertNotIn('node', self.get_network('otn-topology'))


if __name__ == '__main__':
    unittest.main(verbosity=2)
