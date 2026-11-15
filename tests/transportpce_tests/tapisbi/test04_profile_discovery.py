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
Category D — Profile Discovery tests (PRF-01 to PRF-06).

A real TPCE2 with ONC 7.1 simulators serves as the lower controller.
Assertions are dynamic: the test first queries TPCE2 for its actual
profiles, then verifies TPCE1 discovered exactly those profiles with
the correct UUID transformation.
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
    return f"prf-test-ctrl-{suffix}"


class TestTransportPCETapiSbiProfileDiscovery(unittest.TestCase):

    processes = None
    tpce2_proc = None
    sim_processes = None
    tpce2_profiles = []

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

        print("Waiting for TPCE2 profiles...")
        cls.tpce2_profiles = tu._wait_for_tpce2_profiles(timeout=120)  # pylint: disable=protected-access
        print(f"TPCE2 has {len(cls.tpce2_profiles)} profile(s)")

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

    def test_01_PRF01_profile_count_matches_tpce2(self):
        ctrl_id = _ctrl(1)
        try:
            resp, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                    USERNAME, PASSWORD, timeout=300)
            self.assertEqual(resp['status_code'], requests.codes.ok)
            self.assertTrue(discovered,
                            "Discovery should complete successfully")
            tpce1_profiles = tu.find_sbi_profiles(ctrl_id)
            self.assertEqual(len(tpce1_profiles), len(self.tpce2_profiles),
                             f"TPCE1 profile count ({len(tpce1_profiles)}) must match "
                             f"TPCE2 profile count ({len(self.tpce2_profiles)})")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_02_PRF02_profile_uuid_transformation(self):
        if not self.tpce2_profiles:
            self.skipTest("TPCE2 has no profiles — UUID transformation not testable")
        ctrl_id = _ctrl(2)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            tpce1_profiles = tu.find_sbi_profiles(ctrl_id)
            self.assertEqual(len(tpce1_profiles), len(self.tpce2_profiles))

            expected_uuids = {
                tu.transform_uuid(p['uuid'], ctrl_id)
                for p in self.tpce2_profiles if 'uuid' in p
            }
            actual_uuids = {p['uuid'] for p in tpce1_profiles if 'uuid' in p}
            self.assertEqual(actual_uuids, expected_uuids,
                             "Each profile UUID in TPCE1 must equal transform_uuid(original, ctrl_id)")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_03_PRF03_profile_name_entries_present(self):
        if not self.tpce2_profiles:
            self.skipTest("TPCE2 has no profiles — name entry verification not testable")
        ctrl_id = _ctrl(3)
        try:
            _, discovered = tu.register_and_wait(ctrl_id, HOST, PORT,
                                                 USERNAME, PASSWORD, timeout=300)
            self.assertTrue(discovered)
            tpce1_profiles = tu.find_sbi_profiles(ctrl_id)
            self.assertTrue(len(tpce1_profiles) > 0)
            for profile in tpce1_profiles:
                ctrl_name = tu.get_name_value(profile, "controller-id")
                self.assertEqual(ctrl_name, ctrl_id,
                                 "Each profile must have 'controller-id' name entry")
                orig_uuid = tu.get_name_value(profile, "original-uuid")
                self.assertIsNotNone(orig_uuid,
                                     "Each profile must have 'original-uuid' name entry")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_04_PRF04_wrong_credentials_no_profiles_stored(self):
        ctrl_id = _ctrl(4)
        try:
            resp = tu.configure_controller(ctrl_id, HOST, PORT, USERNAME, WRONG_PASSWORD)
            self.assertEqual(resp['status_code'], requests.codes.ok)
            time.sleep(20)
            tpce1_profiles = tu.find_sbi_profiles(ctrl_id)
            self.assertEqual(len(tpce1_profiles), 0,
                             "No profiles should be stored when credentials are wrong")
        finally:
            tu.cleanup_controller(ctrl_id)

    def test_05_PRF05_uuid_deterministic_across_rereg(self):
        if not self.tpce2_profiles:
            self.skipTest("TPCE2 has no profiles — determinism not testable")
        ctrl_id = _ctrl(5)
        try:
            tu.register_and_wait(ctrl_id, HOST, PORT, USERNAME, PASSWORD, timeout=300)
            uuids_run1 = {p['uuid'] for p in tu.find_sbi_profiles(ctrl_id)}

            tu.cleanup_controller(ctrl_id)
            time.sleep(3)

            tu.register_and_wait(ctrl_id, HOST, PORT, USERNAME, PASSWORD, timeout=300)
            uuids_run2 = {p['uuid'] for p in tu.find_sbi_profiles(ctrl_id)}

            self.assertEqual(uuids_run1, uuids_run2,
                             "Profile UUIDs must be identical across re-registrations")
        finally:
            tu.cleanup_controller(ctrl_id)


if __name__ == "__main__":
    unittest.main(verbosity=2)
