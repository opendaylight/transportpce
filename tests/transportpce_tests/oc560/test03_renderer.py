#!/usr/bin/env python
##############################################################################
# Copyright (c) 2026 Orange, Inc. and others. All rights reserved.
#
# All rights reserved. This program and the accompanying materials
# are made available under the terms of the Apache License, Version 2.0
# which accompanies this distribution, and is available at
# http://www.apache.org/licenses/LICENSE-2.0
##############################################################################

# pylint: disable=no-member
# pylint: disable=too-many-public-methods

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


class TestTransportPCERenderer(unittest.TestCase):
    processes = None
    NODE_ID = 'XPDR-OC560'
    NODE_VERSION = 'oc560'
    SIMULATOR = ('txpda', NODE_VERSION)
    NETWORK_TP = 'XPDR1-NETWORK1'
    CLIENT_TP = 'XPDR1-CLIENT2'
    NETWORK_PORT = 'linecard-1-line-port-1'
    CLIENT_PORT = 'linecard-1-client-port-1'
    NETWORK_TRANSCEIVER = 'linecard-1-line-port-1-transceiver'
    CLIENT_TRANSCEIVER = 'linecard-1-client-port-1-transceiver'
    OPTICAL_CHANNEL = 'linecard-1-line-port-1-optical-channel'
    LINE_CHANNEL = '337674248'
    CLIENT_CHANNEL = '270598144'
    SERVICE_NAME = 'service_OC560_transponder'

    @classmethod
    def setUpClass(cls):
        existing = list(test_utils.process_list)
        cls.processes = test_utils.process_list
        cls.addClassCleanup(cls.stop_processes, existing)
        cls.processes = test_utils.start_tpce()
        cls.processes = test_utils.start_sims([cls.SIMULATOR])
        cls.mounted = False

    @classmethod
    def stop_processes(cls, existing):
        for process in reversed(cls.processes):
            if process not in existing and process.poll() is None:
                test_utils.shutdown_process(process)
        cls.processes[:] = existing

    @classmethod
    def remove_metadata(cls):
        response = test_utils_oc.del_metadata()
        if response['status_code'] not in (requests.codes.ok, requests.codes.no_content):
            raise AssertionError(f'Cannot remove metadata: {response}')

    @classmethod
    def disconnect_device(cls):
        if cls.mounted:
            response = test_utils.unmount_device(cls.NODE_ID)
            if response.status_code not in (requests.codes.ok, requests.codes.no_content):
                raise AssertionError(f'Cannot disconnect {cls.NODE_ID}: {response.status_code} {response.text}')
            cls.mounted = False

    def test_01_metadata_insertion(self):
        response = test_utils_oc.metadata_input_oc560()
        self.assertIn(response.status_code, (requests.codes.ok, requests.codes.created, requests.codes.no_content),
                      response.text)
        type(self).addClassCleanup(type(self).remove_metadata)

    def test_02_catalog_insertion(self):
        response = test_utils_oc.catalog_input_oc560()
        self.assertEqual(response.status_code, requests.codes.ok, response.text)

    def test_03_device_connection(self):
        response = test_utils.mount_device(self.NODE_ID, self.SIMULATOR)
        self.assertEqual(response.status_code, requests.codes.created, response.text)
        type(self).mounted = True
        type(self).addClassCleanup(type(self).disconnect_device)

    def test_04_device_connected(self):
        response = test_utils.check_device_connection(self.NODE_ID)
        self.assertEqual(response['status_code'], requests.codes.ok, response)
        self.assertEqual(response['connection-status'], 'connected', response)

    def test_05_network_port_mapping(self):
        response = test_utils.get_portmapping_node_attr(self.NODE_ID, 'mapping', self.NETWORK_TP)
        self.assertEqual(response['status_code'], requests.codes.ok, response)
        mapping = next((entry for entry in response['mapping']
                        if entry['logical-connection-point'] == self.NETWORK_TP), None)
        self.assertIsNotNone(mapping, response)
        self.assertEqual(mapping['supporting-port'], self.NETWORK_PORT)
        self.assertEqual(mapping['supporting-circuit-pack-name'], self.NETWORK_TRANSCEIVER)
        self.assertIn(self.OPTICAL_CHANNEL, mapping['openconfig-info']['supported-optical-channels'])

    def test_06_client_port_mapping(self):
        for tp, port, transceiver in (
                (self.CLIENT_TP, self.CLIENT_PORT, self.CLIENT_TRANSCEIVER),
                ('XPDR1-CLIENT4', 'linecard-1-client-port-2',
                 'linecard-1-client-port-2-transceiver')):
            with self.subTest(tp=tp):
                response = test_utils.get_portmapping_node_attr(self.NODE_ID, 'mapping', tp)
                self.assertEqual(response['status_code'], requests.codes.ok, response)
                mapping = next((entry for entry in response['mapping']
                                if entry['logical-connection-point'] == tp), None)
                self.assertIsNotNone(mapping, response)
                self.assertEqual(mapping['supporting-port'], port)
                self.assertEqual(mapping['supporting-circuit-pack-name'], transceiver)
                self.assertNotIn('supported-interfaces', mapping.get('openconfig-info', {}))

    def test_07_service_path_create(self):
        response = test_utils.transportpce_api_rpc_request(
            'transportpce-device-renderer', 'service-path', {
                'service-name': self.SERVICE_NAME,
                'operation': 'create',
                'zend-operational-mode': 'OC560-800G-124Gbd',
                'center-freq': 194.1,
                'nodes': [{'node-id': self.NODE_ID, 'src-tp': self.CLIENT_TP, 'dest-tp': self.NETWORK_TP}],
            })
        self.assertEqual(response['status_code'], requests.codes.ok, response)
        self.assertTrue(response['output']['success'], response)
        interfaces = [entry for entry in response['output']['node-interface'] if entry['node-id'] == self.NODE_ID]
        self.assertEqual(len(interfaces), 1, response)
        self.assertEqual(set(interfaces[0]['port-id']), {self.NETWORK_PORT, self.CLIENT_PORT})
        self.assertEqual(set(interfaces[0]['transceiver-id']),
                         {self.NETWORK_TRANSCEIVER, self.CLIENT_TRANSCEIVER})
        for tp, port, transceiver in (
                (self.NETWORK_TP, self.NETWORK_PORT, self.NETWORK_TRANSCEIVER),
                (self.CLIENT_TP, self.CLIENT_PORT, self.CLIENT_TRANSCEIVER)):
            with self.subTest(tp=tp):
                mapping_response = test_utils.get_portmapping_node_attr(self.NODE_ID, 'mapping', tp)
                self.assertEqual(mapping_response['status_code'], requests.codes.ok, mapping_response)
                mapping = next((entry for entry in mapping_response['mapping']
                                if entry['logical-connection-point'] == tp), None)
                self.assertIsNotNone(mapping, mapping_response)
                self.assertEqual(mapping['supporting-port'], port)
                self.assertEqual(mapping['supporting-circuit-pack-name'], transceiver)
                self.assertEqual(mapping['port-admin-state'], 'ENABLED')

    def test_08_create_check_optical_channel(self):
        response = test_utils_oc.get_component_config(self.NODE_ID, self.OPTICAL_CHANNEL)
        self.assertEqual(response.status_code, requests.codes.ok, response.text)
        data = response.json()
        config = data['openconfig-platform:component'][0]['openconfig-terminal-device:optical-channel']['config']
        self.assertEqual(int(config['frequency']), 194100000)
        self.assertEqual(int(config['operational-mode']), 1)

    def test_09_create_check_logical_channels(self):
        response = test_utils_oc.get_terminal_device_config(self.NODE_ID)
        self.assertEqual(response.status_code, requests.codes.ok, response.text)
        data = response.json()
        channel_list = data['openconfig-terminal-device:terminal-device']['logical-channels']['channel']
        channels = {str(channel['index']): channel for channel in channel_list}
        self.assertIn(self.CLIENT_CHANNEL, channels)
        self.assertIn(self.LINE_CHANNEL, channels)
        for index in (self.CLIENT_CHANNEL, self.LINE_CHANNEL):
            self.assertEqual(channels[index]['config']['admin-state'], 'ENABLED')
        client = channels[self.CLIENT_CHANNEL]
        self.assertEqual(client['config']['trib-protocol'].split(':')[-1], 'PROT_800GE')
        self.assertEqual(client['ingress']['config']['transceiver'], self.CLIENT_TRANSCEIVER)
        assignments = client['logical-channel-assignments']['assignment']
        self.assertTrue(any(str(assignment['config'].get('logical-channel')) == self.LINE_CHANNEL
                            for assignment in assignments), assignments)

    def test_10_create_check_lasers(self):
        for transceiver, count in ((self.NETWORK_TRANSCEIVER, 1), (self.CLIENT_TRANSCEIVER, 8)):
            with self.subTest(transceiver=transceiver):
                response = test_utils_oc.get_component_config(self.NODE_ID, transceiver)
                self.assertEqual(response.status_code, requests.codes.ok, response.text)
                component = response.json()['openconfig-platform:component'][0]
                channels = component['openconfig-platform-transceiver:transceiver']['physical-channels']['channel']
                self.assertEqual(len(channels), count)
                for channel in channels:
                    self.assertEqual(channel['config']['tx-laser'], True, channel)

    def test_11_service_path_delete(self):
        response = test_utils.transportpce_api_rpc_request(
            'transportpce-device-renderer', 'service-path', {
                'service-name': self.SERVICE_NAME,
                'operation': 'delete',
                'nodes': [{'node-id': self.NODE_ID, 'src-tp': self.CLIENT_TP, 'dest-tp': self.NETWORK_TP}],
            })
        self.assertEqual(response['status_code'], requests.codes.ok, response)
        self.assertTrue(response['output']['success'], response)

    def test_12_delete_check_logical_channels(self):
        response = test_utils_oc.get_terminal_device_config(self.NODE_ID)
        self.assertEqual(response.status_code, requests.codes.ok, response.text)
        data = response.json()
        channel_list = data['openconfig-terminal-device:terminal-device']['logical-channels']['channel']
        channels = {str(channel['index']): channel for channel in channel_list}
        self.assertIn(self.CLIENT_CHANNEL, channels)
        self.assertIn(self.LINE_CHANNEL, channels)
        for index in (self.CLIENT_CHANNEL, self.LINE_CHANNEL):
            self.assertEqual(channels[index]['config']['admin-state'], 'DISABLED')

    def test_13_delete_check_lasers(self):
        for transceiver, count in ((self.NETWORK_TRANSCEIVER, 1), (self.CLIENT_TRANSCEIVER, 8)):
            with self.subTest(transceiver=transceiver):
                response = test_utils_oc.get_component_config(self.NODE_ID, transceiver)
                self.assertEqual(response.status_code, requests.codes.ok, response.text)
                component = response.json()['openconfig-platform:component'][0]
                channels = component['openconfig-platform-transceiver:transceiver']['physical-channels']['channel']
                self.assertEqual(len(channels), count)
                for channel in channels:
                    self.assertEqual(channel['config']['tx-laser'], False, channel)

    def test_14_disconnect(self):
        self.assertTrue(type(self).mounted, 'Device was not mounted by this suite')
        type(self).disconnect_device()


if __name__ == '__main__':
    unittest.main(verbosity=2)
