#!/usr/bin/env python
##############################################################################
# Copyright © 2026 NTT and others.  All rights reserved.
#
# All rights reserved. This program and the accompanying materials
# are made available under the terms of the Apache License, Version 2.0
# which accompanies this distribution, and is available at
# http://www.apache.org/licenses/LICENSE-2.0
##############################################################################

# pylint: disable=no-member
# pylint: disable=too-many-public-methods

"""
Category F — Sync (Re-discovery) tests (SYNC-01 to SYNC-05).

A real TPCE2 with ONC 7.1 simulators serves as the lower controller.
Tests exercise the sync-tapi-sbi-controller RPC which cleans up old
data and re-discovers topology, profiles, and SIPs from TPCE2.
"""

import os
import unittest
import time
import requests
# pylint: disable=wrong-import-order
import sys
sys.path.append('transportpce_tests/common/')
sys.path.append('transportpce_tests/tapisbi/')
# pylint: disable=wrong-import-position
# pylint: disable=import-error
import test_utils  # nopep8
import test_utils_tapisbi as tu  # nopep8

HOST = "127.0.0.1"
PORT = tu.TPCE2_RESTCONF_PORT
USERNAME = "admin"
PASSWORD = "admin"
UNREACHABLE_PORT = 19997

NODE_VERSION = '7.1'


def _ctrl(suffix):
    return f"sync-test-ctrl-{suffix}"


class TestTransportPCETapiSbiSync(unittest.TestCase):

    processes = None
    tpce2_proc = None
    sim_processes = None
    tpce2_t0_uuid = test_utils.T0_FULL_MULTILAYER_TOPO_UUID
    tpce2_profiles = []
    tpce2_sips = []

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
            print("WARNING: TPCE2 T0 topology not ready — sync tests may fail")

        print("Waiting for TPCE2 profiles...")
        cls.tpce2_profiles = tu._wait_for_tpce2_profiles(timeout=120)  # pylint: disable=protected-access
        print(f"TPCE2 has {len(cls.tpce2_profiles)} profile(s)")

        print("Waiting for TPCE2 SIPs...")
        cls.tpce2_sips = tu._wait_for_tpce2_sips(timeout=120)  # pylint: disable=protected-access
        print(f"TPCE2 has {len(cls.tpce2_sips)} SIP(s)")

    @classmethod
    def tearDownClass(cls):
        if cls.tpce2_proc is not None:
            test_utils.shutdown_process(cls.tpce2_proc)
        if cls.sim_processes:
            for process in cls.sim_processes:
                test_utils.shutdown_process(process)
        for process in (cls.processes or []):
            test_utils.shutdown_process(process)
        print("all processes killed")
        test_utils.copy_karaf_log(cls.__name__)
        tu.kill_stale_processes()

    def setUp(self):
        print(f"execution of {self.id().split('.')[-1]}")
        time.sleep(1)

    def tearDown(self):
        for i in range(1, 6):
            tu.cleanup_controller(_ctrl(i))
        time.sleep(2)

    def test_01_SYNC01_sync_rediscover_all_data(self):  # pylint: disable=too-many-locals
        """Register, discover, then sync. Verify topology, profiles, SIPs
        are present before and after sync with same counts and UUIDs."""
        ctrl_id = _ctrl(1)
        try:
            resp, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                    USERNAME, PASSWORD, timeout=300)
            self.assertEqual(resp['status_code'], requests.codes.ok)
            self.assertTrue(discovered,
                            "Initial discovery should complete successfully")

            topo_before = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo_before,
                                 "Topology must exist before sync")
            node_count_before = len(topo_before.get("node", []))
            link_count_before = len(topo_before.get("link", []))

            profiles_before = tu.find_sbi_profiles(ctrl_id)
            profile_uuids_before = {p['uuid'] for p in profiles_before if 'uuid' in p}

            sips_before = tu.find_sbi_sips(ctrl_id)
            sip_uuids_before = {s['uuid'] for s in sips_before if 'uuid' in s}

            log_pos = tu.get_log_size()
            sync_resp = tu.sync_controller(ctrl_id)
            self.assertEqual(sync_resp['status_code'], requests.codes.ok,
                             "Sync RPC should return HTTP 200")
            common = sync_resp['output']['configuration-response-common']
            self.assertEqual(common["response-code"], "200",
                             "response-code should be 200")
            self.assertEqual(common["ack-final-indicator"], "Yes")

            synced = tu.wait_for_sync_complete(ctrl_id, timeout=300, start_pos=log_pos)
            self.assertTrue(synced,
                            "Sync should complete successfully")

            topo_after = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo_after,
                                 "Topology must exist after sync")
            self.assertEqual(len(topo_after.get("node", [])), node_count_before,
                             "Node count must be unchanged after sync")
            self.assertEqual(len(topo_after.get("link", [])), link_count_before,
                             "Link count must be unchanged after sync")

            profiles_after = tu.find_sbi_profiles(ctrl_id)
            profile_uuids_after = {p['uuid'] for p in profiles_after if 'uuid' in p}
            self.assertEqual(profile_uuids_after, profile_uuids_before,
                             "Profile UUIDs must be identical after sync")

            sips_after = tu.find_sbi_sips(ctrl_id)
            sip_uuids_after = {s['uuid'] for s in sips_after if 'uuid' in s}
            self.assertEqual(sip_uuids_after, sip_uuids_before,
                             "SIP UUIDs must be identical after sync")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_02_SYNC02_sync_cleans_stale_data(self):  # pylint: disable=too-many-locals
        """Register, discover, then unmount a device from TPCE2 so its T0
        topology shrinks. Call sync. Verify TPCE1's topology reflects the
        reduced TPCE2 (stale node/link removed, not duplicated)."""
        ctrl_id = _ctrl(2)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered,
                            "Initial discovery should complete successfully")

            topo_before = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo_before)
            node_count_before = len(topo_before.get("node", []))

            print("Unmounting XPDR-C2 from TPCE2 to shrink topology...")
            unmount_url = (
                f"{tu.TPCE2_BASE_URL}/data/network-topology:network-topology"
                f"/topology=topology-netconf/node=XPDR-C2")
            unmount_resp = requests.request(
                "DELETE", unmount_url,
                headers=tu.TYPE_APPLICATION_JSON,
                auth=(tu.ODL_LOGIN, tu.ODL_PWD),
                timeout=tu.REQUEST_TIMEOUT)
            self.assertIn(unmount_resp.status_code, [200, 204],
                          "Unmount of XPDR-C2 should succeed")

            time.sleep(10)
            tpce2_topo = tu.get_tpce2_t0_topology()
            tpce2_node_count_after = len((tpce2_topo or {}).get("node", []))
            print(f"TPCE2 T0 topology now has {tpce2_node_count_after} node(s)")
            self.assertLess(tpce2_node_count_after, node_count_before,
                            "TPCE2 T0 topology should have fewer nodes after unmount")

            log_pos = tu.get_log_size()
            sync_resp = tu.sync_controller(ctrl_id)
            self.assertEqual(sync_resp['status_code'], requests.codes.ok,
                             "Sync RPC should return HTTP 200")
            synced = tu.wait_for_sync_complete(ctrl_id, timeout=300, start_pos=log_pos)
            self.assertTrue(synced,
                            "Sync should complete successfully after topology change")

            topo_after = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo_after)
            node_count_after = len(topo_after.get("node", []))
            self.assertEqual(node_count_after, tpce2_node_count_after,
                             "TPCE1 node count after sync must match reduced TPCE2 T0")
            self.assertLess(node_count_after, node_count_before,
                            "TPCE1 must have fewer nodes after sync (stale data removed)")
        finally:
            tu.cleanup_controller(ctrl_id)
            try:
                tu.mount_device_on_tpce2('XPDR-C2', ('mpdrc', 'oc200'))
                tu.connect_xpdr_to_roadm_on_tpce2(
                    'XPDR-C2', '1', '9', 'ROADM-C1', '1', 'SRG1-PP1-TXRX')
                tu.connect_roadm_to_xpdr_on_tpce2(
                    'ROADM-C1', '1', 'SRG1-PP1-TXRX', 'XPDR-C2', '1', '9')
                time.sleep(10)
            except Exception as exc:  # pylint: disable=broad-exception-caught
                print(f"WARNING: Failed to remount XPDR-C2: {exc}")

    def test_03_SYNC03_empty_controller_id_failure(self):
        """Call sync RPC with empty controller-id. Verify error response."""
        sync_resp = tu.sync_controller("")
        self.assertNotEqual(sync_resp['status_code'], requests.codes.ok,
                            "Sync with empty controller-id should not return HTTP 200")
        self.assertEqual(sync_resp['status_code'], requests.codes.internal_server_error,
                         "Sync with empty controller-id should return HTTP 500")

    def test_04_SYNC04_nonexistent_controller_failure(self):
        """Call sync for a controller-id that was never registered. Verify error."""
        sync_resp = tu.sync_controller("nonexistent-sync-ctrl-12345")
        self.assertNotEqual(sync_resp['status_code'], requests.codes.ok,
                            "Sync for non-existent controller should not return HTTP 200")
        self.assertEqual(sync_resp['status_code'], requests.codes.internal_server_error,
                         "Sync for non-existent controller should return HTTP 500")

    def test_05_SYNC05_unreachable_controller_failure_and_cleanup(self):
        """Register controller pointing to an unreachable port, then call sync.
        Verify RPC fails and no stale data remains in TPCE1 OPERATIONAL."""
        ctrl_id = _ctrl(5)
        try:
            log_pos = tu.get_log_size()
            resp = tu.configure_controller(ctrl_id, HOST, UNREACHABLE_PORT,
                                           USERNAME, PASSWORD)
            self.assertEqual(resp['status_code'], requests.codes.ok,
                             "Registration should succeed even for unreachable port")

            listener_fired = tu.wait_for_new_controller_log(ctrl_id, timeout=30,
                                                            start_pos=log_pos)
            self.assertTrue(listener_fired,
                            "Listener should fire even for an unreachable port")

            time.sleep(10)

            sync_log_pos = tu.get_log_size()
            sync_resp = tu.sync_controller(ctrl_id)
            self.assertNotEqual(sync_resp['status_code'], requests.codes.ok,
                                "Sync RPC should fail for unreachable controller")

            tu.wait_for_sync_failed(ctrl_id, timeout=30, start_pos=sync_log_pos)
            time.sleep(5)

            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNone(topo,
                              "No topology should be stored for unreachable controller after sync")

            profiles = tu.find_sbi_profiles(ctrl_id)
            self.assertEqual(len(profiles), 0,
                             "No profiles should be stored for unreachable controller after sync")

            sips = tu.find_sbi_sips(ctrl_id)
            self.assertEqual(len(sips), 0,
                             "No SIPs should be stored for unreachable controller after sync")

            health = requests.request(
                "GET",
                f"{tu.RESTCONF_BASE_URL}/data/ietf-restconf-monitoring:restconf-state/capabilities",
                headers=tu.TYPE_APPLICATION_JSON,
                auth=(tu.ODL_LOGIN, tu.ODL_PWD),
                timeout=tu.REQUEST_TIMEOUT)
            self.assertIn(health.status_code, [200, 404],
                          "TPCE1 must remain healthy after failed sync")
        finally:
            tu.cleanup_controller(ctrl_id)


if __name__ == "__main__":
    unittest.main(verbosity=2)
