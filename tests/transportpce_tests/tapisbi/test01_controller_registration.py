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
Category A — Controller Registration tests (REG-01 to REG-06).

These tests only exercise the configure-tapi-sbi-controller and
delete-tapi-sbi-controller RPCs and verify the CONFIGURATION datastore.
No lower controller / mock server is needed.
"""

import base64
import json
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


CTRL_ID = "reg-test-ctrl-1"
CTRL_ID_2 = "reg-test-ctrl-2"
HOST = "127.0.0.1"
PORT = 9191
USERNAME = "admin"
PASSWORD = "admin"


class TestTransportPCETapiSbiControllerRegistration(unittest.TestCase):

    processes = None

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
            result = tu.install_tapisbi_feature()
            if (result is None or result.returncode != 0
                    or 'Started' not in (result.stdout or '') + (result.stderr or '')):
                cls.init_failed = True
        if cls.init_failed:
            print("tapisbi feature installation failed...")
            if cls.processes:
                test_utils.shutdown_process(cls.processes[0])
            raise unittest.SkipTest("tapisbi feature installation failed — check karaf_sbi1 log")

    @classmethod
    def tearDownClass(cls):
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
        tu.cleanup_controller(CTRL_ID_2)

    def test_01_REG01_register_mandatory_fields_success(self):
        response = tu.configure_controller(
            CTRL_ID, HOST, PORT, USERNAME, PASSWORD,
            request_id="reg-test-001")
        self.assertEqual(response['status_code'], requests.codes.ok,
                         "HTTP status should be 200")
        common = response['output']['configuration-response-common']
        self.assertEqual(common["response-code"], "200",
                         "response-code should be 200")
        self.assertEqual(common["ack-final-indicator"], "Yes",
                         "ack-final-indicator should be Yes")
        self.assertIn("configured successfully",
                      common["response-message"].lower(),
                      "response-message should indicate success")
        self.assertEqual(common["request-id"], "reg-test-001",
                         "request-id should be echoed back")
        config = tu.get_controller_config(CTRL_ID)
        self.assertEqual(config["status_code"], requests.codes.ok,
                         "Controller should be readable from CONFIGURATION datastore")

    def test_02_REG02_register_missing_mandatory_fields(self):
        cases = [
            # (controller_id, host, username, password, expected_substring)
            (None, HOST, USERNAME, PASSWORD, "Controller ID is required"),
            (CTRL_ID, None, USERNAME, PASSWORD, "Host is required"),
            (CTRL_ID, HOST, None, PASSWORD, "Username is required"),
            (CTRL_ID, HOST, USERNAME, None, "Password is required"),
        ]
        for ctrl_id, host, user, pwd, expected_msg in cases:
            with self.subTest(missing=expected_msg):
                body = {"input": {}}
                if ctrl_id is not None:
                    body["input"]["controller-id"] = ctrl_id
                if host is not None:
                    body["input"]["host"] = host
                if user is not None:
                    body["input"]["username"] = user
                if pwd is not None:
                    body["input"]["password"] = pwd
                response = requests.request(
                    "POST",
                    tu.CONFIGURE_RPC_URL.format(tu.RESTCONF_BASE_URL),
                    data=json.dumps(body),
                    headers=tu.TYPE_APPLICATION_JSON,
                    auth=(tu.ODL_LOGIN, tu.ODL_PWD),
                    timeout=tu.REQUEST_TIMEOUT)
                body_resp = response.json()
                errors = body_resp.get("errors", {}).get("error", [])
                self.assertTrue(
                    len(errors) > 0 or response.status_code != requests.codes.ok,
                    f"Expected error for case: {expected_msg}")
                if errors:
                    error_messages = " ".join(
                        e.get("error-message", "") for e in errors)
                    self.assertIn(expected_msg, error_messages,
                                  f"Error message should contain '{expected_msg}'")

    def test_03_REG03_duplicate_controller_id_rejected(self):
        # First registration succeeds
        resp1 = tu.configure_controller(CTRL_ID, HOST, PORT, USERNAME, PASSWORD)
        self.assertEqual(resp1['status_code'], requests.codes.ok,
                         "First registration should succeed")
        # Second registration with same controller-id must fail
        resp2 = tu.configure_controller(CTRL_ID, "192.168.1.1", 9292,
                                        USERNAME, PASSWORD)
        self.assertEqual(resp2['status_code'], requests.codes.internal_server_error,
                         "Duplicate controller-id should return 500")
        errors = resp2['output'].get("errors", {}).get("error", [])
        self.assertTrue(len(errors) > 0,
                        "Duplicate controller-id must return an error")
        error_msg = errors[0].get("error-message", "")
        self.assertIn("already exists", error_msg,
                      "Error message should mention already exists")

    def test_04_REG04_duplicate_host_port_rejected(self):
        # Register first controller with HOST:PORT
        resp1 = tu.configure_controller(CTRL_ID, HOST, PORT, USERNAME, PASSWORD)
        self.assertEqual(resp1['status_code'], requests.codes.ok,
                         "First registration should succeed")
        # Register second controller with SAME host:port, different ID
        resp2 = tu.configure_controller(CTRL_ID_2, HOST, PORT, USERNAME, PASSWORD)
        self.assertEqual(resp2['status_code'], requests.codes.internal_server_error,
                         "Duplicate host:port should return 500")
        errors = resp2['output'].get("errors", {}).get("error", [])
        self.assertTrue(len(errors) > 0,
                        "Duplicate host:port must return an error")
        error_msg = errors[0].get("error-message", "")
        self.assertIn("already exists", error_msg,
                      "Error message should mention already exists")

    def test_05_REG05_password_stored_encrypted(self):
        resp = tu.configure_controller(CTRL_ID, HOST, PORT, USERNAME, PASSWORD)
        self.assertEqual(resp['status_code'], requests.codes.ok,
                         "Registration should succeed")
        config = tu.get_controller_config(CTRL_ID)
        self.assertEqual(config["status_code"], requests.codes.ok,
                         "Should be able to read controller config")
        body = config.get("body", {})
        ctrl_list = (body
                     .get("transportpce-tapi-sbi-controller:tapi-sbi-controller", []))
        if not ctrl_list:
            ctrl_list = body.get("tapi-sbi-controller", [])
        self.assertTrue(len(ctrl_list) > 0,
                        "Controller entry should be present in datastore")
        stored_password = ctrl_list[0].get("password", "")
        self.assertNotEqual(stored_password, PASSWORD,
                            "Password must not be stored as plaintext")
        self.assertTrue(len(stored_password) > 0,
                        "Encrypted password must be non-empty")
        # AES-GCM result is Base64 — should contain only valid Base64 chars
        try:
            base64.b64decode(stored_password)
        except Exception:  # pylint: disable=broad-exception-caught
            self.fail("Stored password should be valid Base64")

    def test_06_REG06_optional_fields_default_values(self):
        # Omit port, controller-type, and tapi-version — all should default
        resp = tu.configure_controller(CTRL_ID, HOST, None, USERNAME, PASSWORD)
        self.assertEqual(resp['status_code'], requests.codes.ok,
                         "Registration without port/type/version should succeed")
        config = tu.get_controller_config(CTRL_ID)
        self.assertEqual(config["status_code"], requests.codes.ok)
        body = config.get("body", {})
        ctrl_list = (body.get("transportpce-tapi-sbi-controller:tapi-sbi-controller", [])
                     or body.get("tapi-sbi-controller", []))
        self.assertTrue(len(ctrl_list) > 0)
        ctrl = ctrl_list[0]
        self.assertEqual(str(ctrl.get("port", "")), "8182",
                         "Default port should be 8182")
        self.assertEqual(ctrl.get("controller-type", ""), "transportpce",
                         "Default controller-type should be transportpce")
        self.assertEqual(ctrl.get("tapi-version", ""), "2.4.0",
                         "Default tapi-version should be 2.4.0")


if __name__ == "__main__":
    unittest.main(verbosity=2)
