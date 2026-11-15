#!/usr/bin/env python
##############################################################################
# Copyright © 2026 NTT and others.  All rights reserved.
#
# All rights reserved. This program and the accompanying materials
# are made available under the terms of the Apache License, Version 2.0
# which accompanies this distribution, and is available at
# http://www.apache.org/licenses/LICENSE-2.0
##############################################################################

"""
Topology Discovery tests (TOP-01 to TOP-09).

A real TPCE2 (no mock) serves as the lower controller. ONC 7.1 simulators
are started and mounted on TPCE2 with xpdr-roadm links so its TAPI context
has a genuine T0 Full Multi-layer topology. TPCE1 then discovers TPCE2 and
the tests assert that TPCE1's OPERATIONAL datastore reflects the real data.
"""

import os
import unittest
import time
import sys
import requests
sys.path.append('transportpce_tests/common/')
sys.path.append('transportpce_tests/tapisbi/')
# pylint: disable=wrong-import-position
import test_utils  # nopep8
import test_utils_tapisbi as tu  # nopep8

HOST = "127.0.0.1"
PORT = tu.TPCE2_RESTCONF_PORT
USERNAME = "admin"
PASSWORD = "admin"
UNREACHABLE_PORT = 19998

NODE_VERSION = '7.1'


def _ctrl(suffix):
    return f"top-test-ctrl-{suffix}"


def _collect_cep_uuid_errors(cep, expected_topo_uuid):
    """Return parent and client NEP UUID errors for one CEP."""
    parent_nep_errors = []
    client_nep_errors = []
    cep_uuid = cep.get("uuid", "unknown")

    parent_nep = cep.get("parent-node-edge-point")
    if parent_nep:
        parent_topo = parent_nep.get("topology-uuid")
        if parent_topo != expected_topo_uuid:
            parent_nep_errors.append(
                f"CEP {cep_uuid}: parent-node-edge-point "
                f"topology-uuid={parent_topo}, "
                f"expected={expected_topo_uuid}")

    for cnep in cep.get("client-node-edge-point", []):
        client_topo = cnep.get("topology-uuid")
        if client_topo != expected_topo_uuid:
            client_nep_errors.append(
                f"CEP {cep_uuid}: client-node-edge-point "
                f"topology-uuid={client_topo}, "
                f"expected={expected_topo_uuid}")

    return parent_nep_errors, client_nep_errors


def _collect_topology_cep_uuid_errors(nodes, expected_topo_uuid):
    """Count CEPs and aggregate their parent/client NEP UUID errors."""
    cep_count = 0
    parent_nep_errors = []
    client_nep_errors = []
    for node in nodes:
        for nep in node.get("owned-node-edge-point", []):
            cep_list = nep.get("tapi-connectivity:cep-list", {})
            for cep in cep_list.get("connection-end-point", []):
                cep_count += 1
                parent_errors, client_errors = _collect_cep_uuid_errors(
                    cep, expected_topo_uuid)
                parent_nep_errors.extend(parent_errors)
                client_nep_errors.extend(client_errors)

    return cep_count, parent_nep_errors, client_nep_errors


class TestTransportPCETapiSbiTopologyDiscovery(unittest.TestCase):

    processes = None
    tpce2_proc = None
    sim_processes = None
    tpce2_t0_uuid = test_utils.T0_FULL_MULTILAYER_TOPO_UUID

    @classmethod
    def setUpClass(cls):
        cls.init_failed = False
        tu.kill_stale_processes()

        try:
            cls.processes = tu.start_tpce1()
        except SystemExit as exc:
            raise unittest.SkipTest(
                "ODL failed to start — kill stale processes and retry") from exc
        if "NO_ODL_STARTUP" not in os.environ:
            print("installing tapisbi on TPCE1...")
            result = tu.install_tapisbi_feature()
            if (result is None or result.returncode != 0
                    or 'Started' not in (result.stdout or '') + (result.stderr or '')):
                cls.init_failed = True
        if cls.init_failed:
            for process in (cls.processes or []):
                test_utils.shutdown_process(process)
            raise unittest.SkipTest("tapisbi feature installation failed — check karaf_sbi1 log")

        print("Warming up TPCE1 RESTCONF...")
        tu.wait_for_tpce1_restconf(timeout=300)

        try:
            cls.sim_processes = tu.start_sims_tapisbi([
                ('roadma', NODE_VERSION),
                ('roadmc', NODE_VERSION),
                ('mpdrc', 'oc200'),
            ])
        except SystemExit as exc:
            raise unittest.SkipTest(
                f"A simulator failed to start (exit {exc.code}) — check sim logs") from exc

        try:
            cls.tpce2_proc, _ = tu.start_tpce2()
        except SystemExit as exc:
            raise unittest.SkipTest(
                "TPCE2 failed to start — check karaf_sbi2 log") from exc
        if "NO_TPCE2_STARTUP" not in os.environ:
            result = tu.install_feature_on_tpce2("odl-transportpce-tapi")
            if result.returncode != 0:
                print("WARNING: tapi feature on TPCE2 failed — topology may be absent")

        print("Waiting for TPCE2 RESTCONF to be ready...")
        if not tu.wait_for_tpce2_restconf(timeout=600):
            cls.init_failed = True
            raise unittest.SkipTest("TPCE2 RESTCONF not ready — check karaf_sbi2 log")

        print("Loading OC200 metadata and catalog on TPCE2...")
        tu.metadata_input_oc200_on_tpce2()
        tu.catalog_input_oc200_on_tpce2()

        tu.mount_device_on_tpce2('ROADM-A1', ('roadma', NODE_VERSION))
        tu.mount_device_on_tpce2('ROADM-C1', ('roadmc', NODE_VERSION))
        tu.mount_device_on_tpce2('XPDR-C2', ('mpdrc', 'oc200'))

        tu.connect_xpdr_to_roadm_on_tpce2(
            'XPDR-C2', '1', '9', 'ROADM-C1', '1', 'SRG1-PP1-TXRX')
        tu.connect_roadm_to_xpdr_on_tpce2(
            'ROADM-C1', '1', 'SRG1-PP1-TXRX', 'XPDR-C2', '1', '9')

        print("Waiting for TPCE2 T0 topology...")
        if not tu.wait_for_tpce2_t0_topology(timeout=300, min_nodes=3):
            print("WARNING: TPCE2 T0 topology not ready — topology tests may fail")

    @classmethod
    def tearDownClass(cls):
        if cls.tpce2_proc is not None:
            test_utils.shutdown_process(cls.tpce2_proc)
        if cls.sim_processes:
            for process in cls.sim_processes:
                test_utils.shutdown_process(process)
        # pylint: disable=not-an-iterable
        for process in (cls.processes or []):
            test_utils.shutdown_process(process)
        print("all processes killed")
        test_utils.copy_karaf_log(cls.__name__)
        tu.kill_stale_processes()

    def setUp(self):
        print(f"execution of {self.id().split('.')[-1]}")
        time.sleep(1)

    def test_01_TOP01_t0_topology_discovered_and_stored(self):
        ctrl_id = _ctrl(1)
        try:
            resp, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                    USERNAME, PASSWORD, timeout=300)
            self.assertEqual(resp['status_code'], requests.codes.ok)
            self.assertTrue(discovered,
                            "Discovery should complete successfully for real TPCE2")
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo,
                                 "SBI topology for controller should be in TPCE1 OPERATIONAL")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_02_TOP02_topology_uuid_transformation(self):
        ctrl_id = _ctrl(2)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo)
            expected_uuid = tu.transform_uuid(self.tpce2_t0_uuid, ctrl_id)
            self.assertEqual(topo.get("uuid"), expected_uuid,
                             "Stored topology UUID must match transform_uuid(T0_UUID, ctrl_id)")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_03_TOP03_topology_name_entries_correct(self):
        ctrl_id = _ctrl(3)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo)

            stored_ctrl = tu.get_name_value(topo, "controller-id")
            self.assertEqual(stored_ctrl, ctrl_id,
                             "Topology 'controller-id' name entry must match registered ID")

            orig_uuid = tu.get_name_value(topo, "original-uuid")
            self.assertEqual(orig_uuid, self.tpce2_t0_uuid,
                             "Topology 'original-uuid' entry must equal TPCE2's T0 UUID")

            tapi_name = tu.get_name_value(topo, "TAPI Topology Name")
            self.assertIsNotNone(tapi_name,
                                 "Topology must have a 'TAPI Topology Name' entry")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_04_TOP04_node_count_matches_tpce2(self):
        ctrl_id = _ctrl(4)
        try:
            tpce2_topo = tu.get_tpce2_t0_topology()
            expected_node_count = len((tpce2_topo or {}).get("node", []))

            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo)
            actual_nodes = topo.get("node", [])
            self.assertEqual(len(actual_nodes), expected_node_count,
                             "Node count in TPCE1 must match TPCE2's T0 topology node count")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_05_TOP05_link_count_matches_tpce2(self):
        ctrl_id = _ctrl(5)
        try:
            tpce2_topo = tu.get_tpce2_t0_topology()
            expected_link_count = len((tpce2_topo or {}).get("link", []))

            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo)
            actual_links = topo.get("link", [])
            self.assertEqual(len(actual_links), expected_link_count,
                             "Link count in TPCE1 must match TPCE2's T0 topology link count")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_06_TOP06_cep_topology_uuid_transformed(self):
        """Verify that topology-uuid inside CEP parent-node-edge-point and
        client-node-edge-point is rewritten to the transformed SBI topology UUID."""
        ctrl_id = _ctrl(6)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered,
                            "Discovery should complete successfully for real TPCE2")
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo,
                                 "SBI topology must be present in TPCE1 OPERATIONAL")

            expected_topo_uuid = tu.transform_uuid(self.tpce2_t0_uuid, ctrl_id)

            nodes = topo.get("node", [])
            self.assertGreater(len(nodes), 0,
                               "Topology must have at least one node")

            cep_count, parent_nep_errors, client_nep_errors = (
                _collect_topology_cep_uuid_errors(nodes, expected_topo_uuid))

            print(f"Checked {cep_count} CEP(s) across {len(nodes)} node(s)")
            self.assertGreater(cep_count, 0,
                               "Must find at least one CEP in the topology to validate")
            self.assertEqual(
                len(parent_nep_errors), 0,
                "parent-node-edge-point topology-uuid errors:\n"
                + "\n".join(parent_nep_errors))
            self.assertEqual(
                len(client_nep_errors), 0,
                "client-node-edge-point topology-uuid errors:\n"
                + "\n".join(client_nep_errors))
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_07_TOP07_unreachable_port_no_crash(self):
        ctrl_id = _ctrl(7)
        try:
            resp = tu.configure_controller(ctrl_id, HOST, UNREACHABLE_PORT,
                                           USERNAME, PASSWORD)
            self.assertEqual(resp['status_code'], requests.codes.ok)
            time.sleep(15)
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNone(topo,
                              "No topology should be stored for an unreachable port")
            health = requests.request(
                "GET",
                f"{tu.RESTCONF_BASE_URL}/data/ietf-restconf-monitoring:restconf-state/capabilities",
                headers=tu.TYPE_APPLICATION_JSON,
                auth=(tu.ODL_LOGIN, tu.ODL_PWD),
                timeout=tu.REQUEST_TIMEOUT)
            self.assertIn(health.status_code, [200, 404],
                          "TPCE1 must remain healthy after connection-refused discovery")
        finally:
            tu.cleanup_controller(ctrl_id)


if __name__ == "__main__":
    unittest.main(verbosity=2)
