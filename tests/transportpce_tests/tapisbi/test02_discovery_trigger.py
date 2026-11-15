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
Category B — Discovery Trigger tests (TRG-01 to TRG-04).

These tests verify that TapiSbiControllerListener fires on registration
and deletion events. A real TPCE2 instance (no mock) is started as the
lower controller; no simulators are required because only the listener
behaviour is exercised here.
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

CTRL_ID = "trg-test-ctrl-1"
HOST = "127.0.0.1"
PORT = tu.TPCE2_RESTCONF_PORT
USERNAME = "admin"
PASSWORD = "admin"
WRONG_PASSWORD = "wrong-password"
UNREACHABLE_PORT = 19999


class TestTransportPCETapiSbiDiscoveryTrigger(unittest.TestCase):

    processes = None
    tpce2_proc = None

    @classmethod
    def setUpClass(cls):
        cls.init_failed = False
        tu.kill_stale_processes()
        try:
            cls.processes = tu.start_tpce1()
        except SystemExit as exc:
            raise unittest.SkipTest(
                "ODL failed to start — kill stale processes and retry") from exc
        if ("NO_ODL_STARTUP" not in os.environ
                or "USE_LIGHTY" not in os.environ
                or os.environ.get('USE_LIGHTY') != 'True'):
            print("installing tapisbi feature on TPCE1...")
            result = tu.install_tapisbi_feature()
            if (result is None or result.returncode != 0
                    or 'Started' not in (result.stdout or '') + (result.stderr or '')):
                cls.init_failed = True
        if cls.init_failed:
            print("tapisbi feature installation failed...")
            for process in (cls.processes or []):
                test_utils.shutdown_process(process)
            raise unittest.SkipTest("tapisbi feature installation failed — check karaf_sbi1 log")

        print("Warming up TPCE1 RESTCONF...")
        tu.wait_for_tpce1_restconf(timeout=300)

        try:
            cls.tpce2_proc, _ = tu.start_tpce2()
        except SystemExit as exc:
            raise unittest.SkipTest(
                "TPCE2 failed to start — check karaf_sbi2 log") from exc
        if "NO_TPCE2_STARTUP" not in os.environ:
            result = tu.install_feature_on_tpce2("odl-transportpce-tapi")
            if result.returncode != 0:
                print("WARNING: tapi feature installation on TPCE2 failed")

    @classmethod
    def tearDownClass(cls):
        if cls.tpce2_proc is not None:
            test_utils.shutdown_process(cls.tpce2_proc)
        for process in (cls.processes or []):
            test_utils.shutdown_process(process)
        print("all processes killed")
        test_utils.copy_karaf_log(cls.__name__)
        tu.kill_stale_processes()

    def setUp(self):
        print(f"execution of {self.id().split('.')[-1]}")
        time.sleep(1)

    def tearDown(self):
        tu.cleanup_controller(CTRL_ID)
        time.sleep(2)

    def test_01_TRG01_register_fires_listener(self):
        log_pos = tu.get_log_size()
        resp = tu.configure_controller(CTRL_ID, HOST, PORT, USERNAME, PASSWORD,
                                       request_id="trg-001")
        self.assertEqual(resp['status_code'], requests.codes.ok,
                         "Registration RPC should return HTTP 200")
        common = resp['output']['configuration-response-common']
        self.assertEqual(common["response-code"], "200",
                         "response-code should be 200")
        self.assertEqual(common["ack-final-indicator"], "Yes")
        self.assertEqual(common["request-id"], "trg-001")

        listener_fired = tu.wait_for_new_controller_log(CTRL_ID, timeout=30, start_pos=log_pos)
        self.assertTrue(listener_fired,
                        "Log should contain 'New TAPI SBI controller added'")

    def test_02_TRG02_unreachable_port_no_crash(self):
        log_pos = tu.get_log_size()
        resp = tu.configure_controller(CTRL_ID, HOST, UNREACHABLE_PORT,
                                       USERNAME, PASSWORD)
        self.assertEqual(resp['status_code'], requests.codes.ok,
                         "Registration should succeed even for unreachable port")
        common = resp['output']['configuration-response-common']
        self.assertEqual(common["response-code"], "200")

        listener_fired = tu.wait_for_new_controller_log(CTRL_ID, timeout=30, start_pos=log_pos)
        self.assertTrue(listener_fired,
                        "Listener should fire even for an unreachable port")
        time.sleep(10)

        health = requests.request(
            "GET",
            f"{tu.RESTCONF_BASE_URL}/data/ietf-restconf-monitoring:restconf-state/capabilities",
            headers=tu.TYPE_APPLICATION_JSON,
            auth=(tu.ODL_LOGIN, tu.ODL_PWD),
            timeout=tu.REQUEST_TIMEOUT)
        self.assertIn(health.status_code, [200, 404],
                      "TPCE1 must remain reachable after failed discovery")

    def test_03_TRG03_wrong_credentials_no_crash(self):
        log_pos = tu.get_log_size()
        resp = tu.configure_controller(CTRL_ID, HOST, PORT, USERNAME, WRONG_PASSWORD)
        self.assertEqual(resp['status_code'], requests.codes.ok,
                         "Registration should succeed regardless of credentials")
        listener_fired = tu.wait_for_new_controller_log(CTRL_ID, timeout=30, start_pos=log_pos)
        self.assertTrue(listener_fired,
                        "Listener should fire even with wrong credentials")

        time.sleep(10)

        health = requests.request(
            "GET",
            f"{tu.RESTCONF_BASE_URL}/data/ietf-restconf-monitoring:restconf-state/capabilities",
            headers=tu.TYPE_APPLICATION_JSON,
            auth=(tu.ODL_LOGIN, tu.ODL_PWD),
            timeout=tu.REQUEST_TIMEOUT)
        self.assertIn(health.status_code, [200, 404],
                      "TPCE1 must remain reachable after auth-failed discovery")

    def test_04_TRG04_delete_triggers_cleanup(self):
        resp = tu.configure_controller(CTRL_ID, HOST, PORT, USERNAME, PASSWORD)
        self.assertEqual(resp['status_code'], requests.codes.ok)
        tu.wait_for_new_controller_log(CTRL_ID, timeout=30)

        log_pos = tu.get_log_size()
        del_resp = tu.delete_controller(CTRL_ID, request_id="trg-del-001")
        self.assertEqual(del_resp['status_code'], requests.codes.ok,
                         "Delete RPC should return HTTP 200")
        common = del_resp['output']['configuration-response-common']
        self.assertEqual(common["response-code"], "200")

        cleaned = tu.wait_for_cleanup_log(CTRL_ID, timeout=30, start_pos=log_pos)
        self.assertTrue(cleaned,
                        "Log should contain cleanup message after deletion")

        time.sleep(2)
        config = tu.get_controller_config(CTRL_ID)
        self.assertNotEqual(config["status_code"], requests.codes.ok,
                            "Controller should be absent from CONFIGURATION after deletion")


if __name__ == "__main__":
    unittest.main(verbosity=2)
