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


class TestTransportPCEPortmapping(unittest.TestCase):
    processes = None
    NODE_VERSION = 'oc560'
    NODE_ID = 'XPDR-OC560'
    SIMULATOR = ('txpda', NODE_VERSION)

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
        print("all processes killed")
        test_utils.copy_karaf_log(cls.__name__)

    def setUp(self):
        print(f"execution of {self.id().split('.')[-1]}")
        time.sleep(1)

    def test_01_metadata_insertion(self):
        response = test_utils_oc.metadata_input_oc560()
        self.assertEqual(response.status_code, requests.codes.created,
                         test_utils.CODE_SHOULD_BE_201)

    def test_02_catalog_insertion(self):
        response = test_utils_oc.catalog_input_oc560()
        self.assertEqual(response.status_code, requests.codes.ok,
                         test_utils.CODE_SHOULD_BE_200)

    def test_03_xpdr_device_connection(self):
        response = test_utils.mount_device(self.NODE_ID, self.SIMULATOR)
        self.assertEqual(response.status_code, requests.codes.created,
                         test_utils.CODE_SHOULD_BE_201)

    def test_04_xpdr_device_connected(self):
        response = test_utils.check_device_connection(self.NODE_ID)
        self.assertEqual(response['status_code'], requests.codes.ok)
        self.assertEqual(response['connection-status'], 'connected')

    def test_05_xpdr_portmapping_info(self):
        response = test_utils.get_portmapping_node_attr(self.NODE_ID, "node-info", None)
        self.assertEqual(response['status_code'], requests.codes.ok)
        self.assertEqual(
            {'node-type': 'xpdr',
             'node-ip-address': '127.0.0.1',
             'node-clli': '1',
             'openconfig-version': '5.6.0',
             'node-model': 'chassis-1'},
            response['node-info'])

    def test_06_xpdr_portmapping_NETWORK1(self):
        response = test_utils.get_portmapping_node_attr(self.NODE_ID, "mapping", "XPDR1-NETWORK1")
        self.assertEqual(response['status_code'], requests.codes.ok)
        self.assertIn(
            {
                "logical-connection-point": "XPDR1-NETWORK1",
                "xpdr-type": "tpdr",
                "supported-operational-mode": [
                    "OC560-800G-124Gbd"
                ],
                "supporting-port": "linecard-1-line-port-1",
                "supported-interface-capability": [
                    "org-openroadm-port-types:if-otsi-flexo-flexogroup"
                ],
                "lcp-hash-val": "aC5Xfa9E6MU=",
                "openconfig-info": {
                    "supported-optical-channels": [
                        "linecard-1-line-port-1-optical-channel"
                    ]
                },
                "port-oper-state": "ACTIVE",
                "port-direction": "bidirectional",
                "connection-map-lcp": "XPDR1-CLIENT2",
                "rate": "800",
                "supporting-circuit-pack-name": "linecard-1-line-port-1-transceiver",
                "port-qual": "xpdr-network"
            },
            response['mapping'])

    def test_07_xpdr_portmapping_CLIENT2(self):
        response = test_utils.get_portmapping_node_attr(self.NODE_ID, "mapping", "XPDR1-CLIENT2")
        self.assertEqual(response['status_code'], requests.codes.ok)
        expected = {
            "logical-connection-point": "XPDR1-CLIENT2",
            "xpdr-type": "tpdr",
            "supported-operational-mode": [
                "OC560-800G-124Gbd"
            ],
            "supporting-port": "linecard-1-client-port-1",
            "supported-interface-capability": [
                "org-openroadm-port-types:if-800GE"
            ],
            "lcp-hash-val": "Svj5+IfqZtc=",
            "port-oper-state": "ACTIVE",
            "port-direction": "bidirectional",
            "connection-map-lcp": "XPDR1-NETWORK1",
            "rate": "800",
            "supporting-circuit-pack-name": "linecard-1-client-port-1-transceiver",
            "port-qual": "xpdr-client"
        }
        expected_sorted = test_utils.recursive_sort(expected)
        response_sorted = [
            test_utils.recursive_sort(item) for item in response['mapping']
        ]
        self.assertIn(expected_sorted, response_sorted)

    def test_08_xpdr_portmapping_NETWORK3(self):
        response = test_utils.get_portmapping_node_attr(self.NODE_ID, "mapping", "XPDR1-NETWORK3")
        self.assertEqual(response['status_code'], requests.codes.ok)
        self.assertIn(
            {
                "logical-connection-point": "XPDR1-NETWORK3",
                "xpdr-type": "tpdr",
                "supported-operational-mode": [
                    "OC560-800G-124Gbd"
                ],
                "supporting-port": "linecard-1-line-port-2",
                "supported-interface-capability": [
                    "org-openroadm-port-types:if-otsi-flexo-flexogroup"
                ],
                "lcp-hash-val": "aC5Xfa9E6Mc=",
                "openconfig-info": {
                    "supported-optical-channels": [
                        "linecard-1-line-port-2-optical-channel"
                    ]
                },
                "port-oper-state": "ACTIVE",
                "port-direction": "bidirectional",
                "connection-map-lcp": "XPDR1-CLIENT4",
                "rate": "800",
                "supporting-circuit-pack-name": "linecard-1-line-port-2-transceiver",
                "port-qual": "xpdr-network"
            },
            response['mapping'])

    def test_09_xpdr_portmapping_CLIENT4(self):
        response = test_utils.get_portmapping_node_attr(self.NODE_ID, "mapping", "XPDR1-CLIENT4")
        self.assertEqual(response['status_code'], requests.codes.ok)
        expected = {
            "logical-connection-point": "XPDR1-CLIENT4",
            "xpdr-type": "tpdr",
            "supported-operational-mode": [
                "OC560-800G-124Gbd"
            ],
            "supporting-port": "linecard-1-client-port-2",
            "supported-interface-capability": [
                "org-openroadm-port-types:if-800GE"
            ],
            "lcp-hash-val": "Svj5+IfqZtE=",
            "port-oper-state": "ACTIVE",
            "port-direction": "bidirectional",
            "connection-map-lcp": "XPDR1-NETWORK3",
            "rate": "800",
            "supporting-circuit-pack-name": "linecard-1-client-port-2-transceiver",
            "port-qual": "xpdr-client"
        }
        expected_sorted = test_utils.recursive_sort(expected)
        response_sorted = [
            test_utils.recursive_sort(item) for item in response['mapping']
        ]
        self.assertIn(expected_sorted, response_sorted)

    def test_10_check_mccapprofile(self):
        res = test_utils.get_portmapping_node_attr(self.NODE_ID, "mc-capabilities", "XPDR-mcprofile")
        self.assertEqual(res['status_code'], requests.codes.ok)
        self.assertEqual(res['mc-capabilities'][0]['mc-node-name'], 'XPDR-mcprofile')
        self.assertEqual(float(res['mc-capabilities'][0]['center-freq-granularity']), 6.25)
        self.assertEqual(float(res['mc-capabilities'][0]['slot-width-granularity']), 12.5)

    def test_11_xpdr_device_disconnection(self):
        response = test_utils.unmount_device(self.NODE_ID)
        self.assertIn(response.status_code, (requests.codes.ok, requests.codes.no_content))


if __name__ == '__main__':
    unittest.main(verbosity=2)
