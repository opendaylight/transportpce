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
Category E — SIP Discovery tests (SIP-01 to SIP-08).

A real TPCE2 with ONC 7.1 simulators serves as the lower controller.
Assertions are dynamic: the test queries TPCE2 for its actual SIPs and
verifies TPCE1 discovered exactly those SIPs with correct UUID transforms.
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
WRONG_PASSWORD = "wrong-password"

NODE_VERSION = '7.1'


def _ctrl(suffix):
    return f"sip-test-ctrl-{suffix}"


class TestTransportPCETapiSbiSipDiscovery(unittest.TestCase):

    processes = None
    tpce2_proc = None
    sim_processes = None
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
                print("WARNING: tapi feature on TPCE2 failed")

        print("Waiting for TPCE2 RESTCONF to be ready...")
        if not tu.wait_for_tpce2_restconf(timeout=600):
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
        tu.wait_for_tpce2_t0_topology(timeout=300, min_nodes=3)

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

    def test_01_SIP01_sip_count_matches_tpce2(self):
        ctrl_id = _ctrl(1)
        try:
            resp, discovered, tpce1_sips, store_errors = tu.register_and_wait_verified(
                ctrl_id, HOST, PORT, USERNAME, PASSWORD,
                timeout=300, expected_sip_count=len(self.tpce2_sips))
            self.assertEqual(resp['status_code'], requests.codes.ok)
            self.assertTrue(discovered,
                            "Discovery should complete successfully")
            store_err_summary = (
                f"; {len(store_errors)} SIP commit failure(s) in TPCE1 log"
                f" — Java defect: TransformationServiceImpl.saveSipInContext"
                f" drops SIPs missing 'supported-cep-layer-protocol-qualifier-instances'"
                if store_errors else "")
            self.assertEqual(len(tpce1_sips), len(self.tpce2_sips),
                             f"TPCE1 SIP count ({len(tpce1_sips)}) must match "
                             f"TPCE2 SIP count ({len(self.tpce2_sips)})"
                             f"{store_err_summary}")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_02_SIP02_sip_uuid_transformation(self):
        if not self.tpce2_sips:
            self.skipTest("TPCE2 has no SIPs — UUID transformation not testable")
        ctrl_id = _ctrl(2)
        try:
            _, discovered, tpce1_sips, store_errors = tu.register_and_wait_verified(
                ctrl_id, HOST, PORT, USERNAME, PASSWORD,
                timeout=300, expected_sip_count=len(self.tpce2_sips))
            self.assertTrue(discovered)
            store_err_summary = (
                f"; {len(store_errors)} SIP commit failure(s) in TPCE1 log"
                f" — Java defect: TransformationServiceImpl.saveSipInContext"
                f" drops SIPs missing 'supported-cep-layer-protocol-qualifier-instances'"
                if store_errors else "")
            self.assertEqual(len(tpce1_sips), len(self.tpce2_sips),
                             f"TPCE1 SIP count ({len(tpce1_sips)}) must match "
                             f"TPCE2 SIP count ({len(self.tpce2_sips)})"
                             f"{store_err_summary}")

            expected_uuids = {
                tu.transform_uuid(s['uuid'], ctrl_id)
                for s in self.tpce2_sips if 'uuid' in s
            }
            actual_uuids = {s['uuid'] for s in tpce1_sips if 'uuid' in s}
            self.assertEqual(actual_uuids, expected_uuids,
                             "Each SIP UUID in TPCE1 must equal transform_uuid(original, ctrl_id)")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_03_SIP03_onep_references_transformed_sip_uuid(self):
        if not self.tpce2_sips:
            self.skipTest("TPCE2 has no SIPs — ONEP reference test not applicable")
        ctrl_id = _ctrl(3)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            topo = tu.find_sbi_topology(ctrl_id)
            self.assertIsNotNone(topo, "Topology must exist for ONEP reference check")

            expected_sip_uuids = {
                tu.transform_uuid(s['uuid'], ctrl_id)
                for s in self.tpce2_sips if 'uuid' in s
            }

            onep_sip_uuids = set()
            for node in topo.get("node", []):
                for onep in node.get("owned-node-edge-point", []):
                    for msip in onep.get("mapped-service-interface-point", []):
                        sip_uuid = msip.get("service-interface-point-uuid", "")
                        if sip_uuid:
                            onep_sip_uuids.add(sip_uuid)

            common = expected_sip_uuids & onep_sip_uuids
            self.assertTrue(len(common) > 0 or len(expected_sip_uuids) == 0,
                            "At least one ONEP must reference a transformed SIP UUID")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_04_SIP04_sip_name_entries_present(self):
        if not self.tpce2_sips:
            self.skipTest("TPCE2 has no SIPs — name entry verification not testable")
        ctrl_id = _ctrl(4)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            tpce1_sips = tu.find_sbi_sips(ctrl_id)
            self.assertTrue(len(tpce1_sips) > 0)
            for sip in tpce1_sips:
                ctrl_name = tu.get_name_value(sip, "controller-id")
                self.assertEqual(ctrl_name, ctrl_id,
                                 "Each SIP must have 'controller-id' name entry")
                orig_uuid = tu.get_name_value(sip, "original-uuid")
                self.assertIsNotNone(orig_uuid,
                                     "Each SIP must have 'original-uuid' name entry")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_05_SIP05_wrong_credentials_no_sips_stored(self):
        ctrl_id = _ctrl(5)
        try:
            resp = tu.configure_controller(ctrl_id, HOST, PORT, USERNAME, WRONG_PASSWORD)
            self.assertEqual(resp['status_code'], requests.codes.ok)
            time.sleep(20)
            tpce1_sips = tu.find_sbi_sips(ctrl_id)
            self.assertEqual(len(tpce1_sips), 0,
                             "No SIPs should be stored when credentials are wrong")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_06_SIP06_two_controllers_distinct_sip_uuids(self):
        if not self.tpce2_sips:
            self.skipTest("TPCE2 has no SIPs — distinct UUID test not applicable")
        ctrl_id_a = _ctrl("6a")
        ctrl_id_b = _ctrl("6b")
        try:
            _, _, sips_a, errors_a = tu.register_and_wait_verified(
                ctrl_id_a, HOST, PORT, USERNAME, PASSWORD,
                timeout=300, expected_sip_count=len(self.tpce2_sips))
            tu.cleanup_controller(ctrl_id_a, retries=5, delay=5)
            time.sleep(3)
            _, _, sips_b, errors_b = tu.register_and_wait_verified(
                ctrl_id_b, HOST, PORT, USERNAME, PASSWORD,
                timeout=300, expected_sip_count=len(self.tpce2_sips))

            store_err_summary = (
                f"; commit errors: ctrl_a={len(errors_a)}, ctrl_b={len(errors_b)}"
                f" — Java defect: TransformationServiceImpl.saveSipInContext"
                f" drops SIPs missing 'supported-cep-layer-protocol-qualifier-instances'"
                if errors_a or errors_b else "")
            self.assertEqual(len(sips_a), len(self.tpce2_sips),
                             f"ctrl_a SIP count ({len(sips_a)}) must match "
                             f"TPCE2 ({len(self.tpce2_sips)}){store_err_summary}")
            self.assertEqual(len(sips_b), len(self.tpce2_sips),
                             f"ctrl_b SIP count ({len(sips_b)}) must match "
                             f"TPCE2 ({len(self.tpce2_sips)}){store_err_summary}")

            uuids_a = {s['uuid'] for s in sips_a}
            uuids_b = {s['uuid'] for s in sips_b}
            self.assertTrue(uuids_a.isdisjoint(uuids_b),
                            "SIP UUIDs must be distinct across controllers even for same TPCE2")
        finally:
            tu.cleanup_controller(ctrl_id_a)
            tu.cleanup_controller(ctrl_id_b)

    def test_07_SIP07_uuid_deterministic_across_rereg(self):
        if not self.tpce2_sips:
            self.skipTest("TPCE2 has no SIPs — determinism not testable")
        ctrl_id = _ctrl(7)
        try:
            tu.register_and_wait(ctrl_id, HOST, PORT, USERNAME, PASSWORD, timeout=300)
            uuids_run1 = {s['uuid'] for s in tu.find_sbi_sips(ctrl_id)}

            tu.cleanup_controller(ctrl_id)
            time.sleep(3)

            tu.register_and_wait(ctrl_id, HOST, PORT, USERNAME, PASSWORD, timeout=300)
            uuids_run2 = {s['uuid'] for s in tu.find_sbi_sips(ctrl_id)}

            self.assertEqual(uuids_run1, uuids_run2,
                             "SIP UUIDs must be identical across re-registrations")
        finally:
            tu.cleanup_controller(ctrl_id)


if __name__ == "__main__":
    unittest.main(verbosity=2)
