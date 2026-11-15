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
Utility helpers for TAPI-SBI functional tests.

Provides:
- RPC wrappers: configure / delete / sync controller
- Datastore GET helpers: controller config, topology, profiles, SIPs
- UUID transformation matching Java's UUID.nameUUIDFromBytes (MD5/v3)
"""
# pylint: disable=too-many-lines

import hashlib
import json
import os
import re
import shutil
import socket
import subprocess
import sys
import time
import uuid as uuidlib

import requests

# pylint: disable=wrong-import-position
# pylint: disable=import-error
sys.path.append('transportpce_tests/common/')
import test_utils  # nopep8
import test_utils_oc  # nopep8

# ---------------------------------------------------------------------------
# Constants
# ---------------------------------------------------------------------------

RESTCONF_BASE_URL = test_utils.RESTCONF_BASE_URL
ODL_LOGIN = test_utils.ODL_LOGIN
ODL_PWD = test_utils.ODL_PWD
REQUEST_TIMEOUT = test_utils.REQUEST_TIMEOUT
TYPE_APPLICATION_JSON = test_utils.TYPE_APPLICATION_JSON
TPCE_LOG = test_utils.TPCE_LOG

CONFIGURE_RPC_URL = (
    "{}/operations/transportpce-tapi-sbi-controller:configure-tapi-sbi-controller"
)
DELETE_RPC_URL = (
    "{}/operations/transportpce-tapi-sbi-controller:delete-tapi-sbi-controller"
)
SYNC_RPC_URL = (
    "{}/operations/transportpce-tapi-sbi-controller:sync-tapi-sbi-controller"
)
CONTROLLER_CONFIG_URL = (
    "{}/data/org-openroadm-service:controller-behaviour-settings"
    "/transportpce-tapi-sbi-controller:tapi-sbi-controllers"
    "/transportpce-tapi-sbi-controller:tapi-sbi-controller={}?content=config"
)
TOPOLOGY_CONTEXT_URL = (
    "{}/data/tapi-common:context/tapi-topology:topology-context?content=nonconfig"
)
TAPI_CONTEXT_URL = (
    "{}/data/tapi-common:context?content=nonconfig"
)

TAPI_SBI_RPC_TIMEOUT = 120

_REPO_ROOT = os.path.normpath(os.path.join(
    os.path.dirname(os.path.realpath(__file__)), '..', '..', '..'))

KARAF_SBI1_ASSEMBLY = os.path.join(_REPO_ROOT, 'karaf_sbi1', 'target', 'assembly')
KARAF_SBI2_ASSEMBLY = os.path.join(_REPO_ROOT, 'karaf_sbi2', 'target', 'assembly')

KARAF_SBI1_ENV = os.path.join(_REPO_ROOT, 'tests', 'karaf_sbi1.env')
KARAF_SBI2_ENV = os.path.join(_REPO_ROOT, 'tests', 'karaf_sbi2.env')

TPCE1_RESTCONF_PORT = 8192
TPCE2_RESTCONF_PORT = 8193
TPCE1_SSH_PORT = 8106
TPCE2_SSH_PORT = 8107

_RESTCONF_PATH = test_utils.RESTCONF_PATH_PREFIX[test_utils.RESTCONF_VERSION]
TPCE1_BASE_URL = f"http://localhost:{TPCE1_RESTCONF_PORT}{_RESTCONF_PATH}"
TPCE2_BASE_URL = f"http://localhost:{TPCE2_RESTCONF_PORT}{_RESTCONF_PATH}"

TPCE2_LOG = os.path.join(KARAF_SBI2_ASSEMBLY, 'data', 'log', 'karaf.log')


def transform_uuid(original_uuid, controller_id):
    """Compute the transformed UUID using the same formula as TransformationServiceImpl."""
    combined = (original_uuid + controller_id).encode("utf-8")
    md5_bytes = bytearray(hashlib.md5(combined).digest())
    md5_bytes[6] = (md5_bytes[6] & 0x0F) | 0x30  # version 3
    md5_bytes[8] = (md5_bytes[8] & 0x3F) | 0x80  # variant
    return str(uuidlib.UUID(bytes=bytes(md5_bytes)))


def _tapi_sbi_rpc_request(api_module, rpc, payload, timeout=TAPI_SBI_RPC_TIMEOUT):
    """POST a RESTCONF RPC with a longer timeout than the default 30 s.

    The configure and sync TAPI-SBI RPCs are synchronous — they trigger full
    discovery (topology + profiles + SIPs) which can exceed the default
    REQUEST_TIMEOUT (30 s) on resource-constrained VMs.
    """
    url = f"{RESTCONF_BASE_URL}/operations/{api_module}:{rpc}"
    data = json.dumps({'input': payload}) if payload is not None else None
    response = requests.request(
        "POST", url, data=data,
        headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD),
        timeout=timeout)
    result = {'status_code': response.status_code}
    if response.status_code == requests.codes.no_content:  # pylint: disable=no-member
        result['output'] = None
    elif response.text:
        try:
            res = response.json()
            if response.status_code == requests.codes.internal_server_error:  # pylint: disable=no-member
                result['output'] = res
            else:
                return_key = f"{api_module}:output"
                result['output'] = res.get(return_key, res.get("output", {}))
        except ValueError:
            result['output'] = {}
    else:
        result['output'] = None
    return result


# pylint: disable=too-many-arguments,too-many-positional-arguments
def configure_controller(controller_id, host, port, username, password,
                         controller_type=None, tapi_version=None, request_id=None):
    """POST configure-tapi-sbi-controller RPC. Returns dict {status_code, output}."""
    payload = {
        "controller-id": controller_id,
        "host": host,
        "username": username,
        "password": password,
    }
    if port is not None:
        payload["port"] = port
    if controller_type is not None:
        payload["controller-type"] = controller_type
    if tapi_version is not None:
        payload["tapi-version"] = tapi_version
    if request_id is not None:
        payload["sdnc-request-header"] = {"request-id": request_id}
    return _tapi_sbi_rpc_request(
        "transportpce-tapi-sbi-controller",
        "configure-tapi-sbi-controller",
        payload)


def delete_controller(controller_id, request_id=None):
    """POST delete-tapi-sbi-controller RPC. Returns dict {status_code, output}."""
    payload = {"controller-id": controller_id}
    if request_id is not None:
        payload["sdnc-request-header"] = {"request-id": request_id}
    return _tapi_sbi_rpc_request(
        "transportpce-tapi-sbi-controller",
        "delete-tapi-sbi-controller",
        payload)


def sync_controller(controller_id, request_id=None):
    """POST sync-tapi-sbi-controller RPC. Returns dict {status_code, output}."""
    payload = {"controller-id": controller_id}
    if request_id is not None:
        payload["sdnc-request-header"] = {"request-id": request_id}
    return _tapi_sbi_rpc_request(
        "transportpce-tapi-sbi-controller",
        "sync-tapi-sbi-controller",
        payload)


def get_controller_config(controller_id):
    """GET controller entry from CONFIGURATION datastore. Returns dict with status_code + body."""
    response = requests.request(
        "GET",
        CONTROLLER_CONFIG_URL.format(RESTCONF_BASE_URL, controller_id),
        headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD),
        timeout=REQUEST_TIMEOUT)
    result = {"status_code": response.status_code}
    if response.text:
        try:
            result["body"] = response.json()
        except ValueError:
            result["body"] = {}
    return result


def get_topology_context():
    """GET entire topology-context from OPERATIONAL datastore."""
    response = requests.request(
        "GET",
        TOPOLOGY_CONTEXT_URL.format(RESTCONF_BASE_URL),
        headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD),
        timeout=REQUEST_TIMEOUT)
    result = {"status_code": response.status_code}
    if response.text:
        try:
            result["body"] = response.json()
        except ValueError:
            result["body"] = {}
    return result


def get_tapi_context():
    """GET tapi-common:context from OPERATIONAL datastore (for profiles + SIPs)."""
    response = requests.request(
        "GET",
        TAPI_CONTEXT_URL.format(RESTCONF_BASE_URL),
        headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD),
        timeout=REQUEST_TIMEOUT)
    result = {"status_code": response.status_code}
    if response.text:
        try:
            result["body"] = response.json()
        except ValueError:
            result["body"] = {}
    return result


def find_sbi_topology(controller_id):
    """Return the OPERATIONAL topology whose controller-id name matches, or None."""
    result = get_topology_context()
    if result["status_code"] != 200:
        return None
    body = result.get("body", {})
    topo_ctx = body.get("tapi-topology:topology-context", {})
    topologies = topo_ctx.get("topology", [])
    for topo in topologies:
        names = topo.get("name", [])
        for name_entry in names:
            if (name_entry.get("value-name") == "controller-id"
                    and name_entry.get("value") == controller_id):
                return topo
    return None


def find_sbi_profiles(controller_id):
    """Return list of OPERATIONAL profiles whose controller-id name matches."""
    result = get_tapi_context()
    if result["status_code"] not in (200, 204):
        return []
    ctx = result.get("body", {}).get("tapi-common:context", {})
    profiles = ctx.get("profile", [])
    matched = []
    for prf in profiles:
        for name_entry in prf.get("name", []):
            if (name_entry.get("value-name") == "controller-id"
                    and name_entry.get("value") == controller_id):
                matched.append(prf)
                break
    return matched


def find_sbi_sips(controller_id):
    """Return list of OPERATIONAL SIPs whose controller-id name matches."""
    result = get_tapi_context()
    if result["status_code"] not in (200, 204):
        return []
    ctx = result.get("body", {}).get("tapi-common:context", {})
    sips = ctx.get("service-interface-point", [])
    matched = []
    for sip in sips:
        for name_entry in sip.get("name", []):
            if (name_entry.get("value-name") == "controller-id"
                    and name_entry.get("value") == controller_id):
                matched.append(sip)
                break
    return matched


def get_name_value(obj, value_name):
    """Extract a specific name value from a TAPI object's name list."""
    for entry in obj.get("name", []):
        if entry.get("value-name") == value_name:
            return entry.get("value")
    return None


def get_log_size():
    """Return current byte size of TPCE_LOG, or 0 if the file does not exist."""
    try:
        return os.path.getsize(TPCE_LOG)
    except OSError:
        return 0


def _wait_until_log_contains_from(log_file, regexps, time_to_wait, start_pos):
    """Like test_utils.wait_until_log_contains but seeks to start_pos instead of end."""
    stringfound = False
    try:
        with test_utils.TimeOut(seconds=time_to_wait):
            while not os.path.exists(log_file):
                time.sleep(0.2)
            with open(log_file, 'r', encoding='utf-8') as filelogs:
                filelogs.seek(start_pos)
                print("Searching for patterns in " + os.path.basename(log_file),
                      end='... ', flush=True)
                compiled_regexps = [re.compile(regexp) for regexp in regexps]
                while True:
                    line = filelogs.readline()
                    if any(c.search(line) for c in compiled_regexps):
                        print('Pattern found!', end=' ')
                        stringfound = True
                        break
                    if not line:
                        time.sleep(0.1)
    except TimeoutError:
        print('Pattern not found after ' + str(time_to_wait), end=' seconds! ', flush=True)
    except PermissionError:
        print('Permission Error when trying to access the log file', end=' ... ', flush=True)
    return stringfound


def wait_for_discovery_complete(controller_id, timeout=300):
    pattern = f"Discovery completed successfully for controller: {controller_id}"
    return test_utils.wait_until_log_contains(TPCE_LOG, [pattern], timeout)


def wait_for_sync_complete(controller_id, timeout=300, start_pos=None):
    """Wait for 'Sync completed successfully for controller: {id}' in TPCE1 log."""
    pattern = f"Sync completed successfully for controller: {controller_id}"
    if start_pos is not None:
        return _wait_until_log_contains_from(TPCE_LOG, [pattern], timeout, start_pos)
    return test_utils.wait_until_log_contains(TPCE_LOG, [pattern], timeout)


def wait_for_sync_failed(controller_id, timeout=120, start_pos=None):
    """Wait for 'Discovery failed during sync' log entry for the given controller."""
    pattern = f"Discovery failed during sync for controller: {controller_id}"
    if start_pos is not None:
        return _wait_until_log_contains_from(TPCE_LOG, [pattern], timeout, start_pos)
    return test_utils.wait_until_log_contains(TPCE_LOG, [pattern], timeout)


def wait_for_new_controller_log(controller_id, timeout=30, start_pos=None):
    pattern = f"New TAPI SBI controller added: {controller_id}"
    if start_pos is not None:
        return _wait_until_log_contains_from(TPCE_LOG, [pattern], timeout, start_pos)
    return test_utils.wait_until_log_contains(TPCE_LOG, [pattern], timeout)


def wait_for_cleanup_log(controller_id, timeout=30, start_pos=None):
    pattern = f"Cleaning up controller: {controller_id}"
    if start_pos is not None:
        return _wait_until_log_contains_from(TPCE_LOG, [pattern], timeout, start_pos)
    return test_utils.wait_until_log_contains(TPCE_LOG, [pattern], timeout)


def wait_for_log_from(patterns, time_to_wait, start_pos):
    """Search TPCE_LOG from start_pos for any of the given patterns."""
    return _wait_until_log_contains_from(TPCE_LOG, patterns, time_to_wait, start_pos)


def wait_for_config_missing_log(controller_id, timeout=30):
    pattern = f"Failed to retrieve controller configuration for: {controller_id}"
    return test_utils.wait_until_log_contains(TPCE_LOG, [pattern], timeout)


# pylint: disable=too-many-arguments,too-many-positional-arguments
def register_and_wait(controller_id, host="127.0.0.1", port=9191,
                      username="admin", password="admin", timeout=300):
    """Register controller and wait for discovery to complete. Returns (response, discovered)."""
    log_pos = get_log_size()
    resp = configure_controller(controller_id, host, port, username, password)
    if resp['status_code'] != 200:
        return resp, False
    pattern = f"Discovery completed successfully for controller: {controller_id}"
    discovered = _wait_until_log_contains_from(TPCE_LOG, [pattern], timeout, log_pos)
    return resp, discovered


def cleanup_controller(controller_id, retries=3, delay=3):
    """Delete controller with retries. Handles race where configure is still in-flight."""
    for attempt in range(retries):
        try:
            resp = delete_controller(controller_id)
            time.sleep(delay)
            if resp.get('status_code') == 200:
                return
        except Exception:  # pylint: disable=broad-exception-caught
            pass
        if attempt < retries - 1:
            time.sleep(delay)


def get_sip_store_errors(controller_id, start_pos=0):
    """Scan TPCE1 karaf.log from start_pos for SIP datastore commit failures.

    Returns a list of error summary strings for any SIP that failed to be
    stored for the given controller_id.  An empty list means no errors were
    found (not necessarily that all SIPs persisted successfully).
    """
    errors = []
    pattern = re.compile(
        r'Failed to store SIP ([0-9a-f-]+) in context for controller '
        + re.escape(controller_id))
    try:
        with open(TPCE_LOG, 'r', encoding='utf-8', errors='replace') as log_file:
            log_file.seek(start_pos)
            for line in log_file:
                match_obj = pattern.search(line)
                if match_obj:
                    errors.append(f"SIP {match_obj.group(1)} commit failed")
    except OSError:
        pass
    return errors


def wait_for_tpce1_sips(controller_id, expected_count, timeout=30):
    """Poll TPCE1 datastore until the SIP count for controller_id stabilises.

    Polls every 3 s until either ``expected_count`` SIPs appear or the timeout
    expires.  Returns the final list of persisted SIPs regardless of count so
    the caller can compare and report the discrepancy.
    """
    deadline = time.time() + timeout
    sips = []
    while time.time() < deadline:
        sips = find_sbi_sips(controller_id)
        if len(sips) >= expected_count:
            return sips
        time.sleep(3)
    return sips


# pylint: disable=too-many-arguments,too-many-positional-arguments
def register_and_wait_verified(controller_id, host="127.0.0.1", port=9191,
                               username="admin", password="admin",
                               timeout=300, expected_sip_count=None):
    """Register a controller, wait for discovery completion, then verify persistence.

    Unlike ``register_and_wait``, this function:
    - Polls the TPCE1 datastore after the discovery log message appears to
      confirm that SIPs were actually persisted (not just processed).
    - Scans the TPCE1 log for SIP datastore commit errors and surfaces them.
    - Returns ``(response, discovered, persisted_sips, store_errors)`` so
      the caller has all information needed to assert correctly.

    Parameters
    ----------
    controller_id : str
        Controller identifier used in the RPC and for filtering SIPs.
    host, port, username, password : str/int
        Connection parameters for the southbound controller.
    timeout : int
        Seconds to wait for the discovery-completed log entry.
    expected_sip_count : int or None
        If given, poll the datastore until this many SIPs appear (or until a
        short grace period expires).  Helps absorb async write latency.

    Returns
    -------
    tuple : (resp_dict, discovered_bool, persisted_sips_list, store_errors_list)
    """
    log_pos = get_log_size()
    resp = configure_controller(controller_id, host, port, username, password)
    if resp['status_code'] != 200:
        return resp, False, [], []

    pattern = f"Discovery completed successfully for controller: {controller_id}"
    discovered = _wait_until_log_contains_from(TPCE_LOG, [pattern], timeout, log_pos)

    store_errors = get_sip_store_errors(controller_id, start_pos=log_pos)

    grace = min(30, timeout // 3) if expected_sip_count else 5
    persisted_sips = wait_for_tpce1_sips(
        controller_id,
        expected_count=expected_sip_count if expected_sip_count is not None else 1,
        timeout=grace)

    if store_errors:
        print(f"[{controller_id}] WARNING: {len(store_errors)} SIP commit error(s) "
              f"found in TPCE1 log (Java datastore validation failures):")
        for err in store_errors[:5]:
            print(f"  {err}")
        if len(store_errors) > 5:
            print(f"  ... and {len(store_errors) - 5} more")

    if expected_sip_count is not None and len(persisted_sips) != expected_sip_count:
        print(f"[{controller_id}] SIP count mismatch: "
              f"expected {expected_sip_count}, "
              f"persisted {len(persisted_sips)}, "
              f"commit errors {len(store_errors)}")
        if store_errors:
            print(f"[{controller_id}] Java defect: TransformationServiceImpl.saveSipInContext "
                  f"silently drops SIPs whose southbound data lacks mandatory "
                  f"'supported-cep-layer-protocol-qualifier-instances'. "
                  f"Fix required in TransformationServiceImpl (Java-only change).")

    return resp, discovered, persisted_sips, store_errors


def _wait_for_port_free(port, timeout=30):
    """Return True if TCP *port* on localhost is free within *timeout* seconds."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        try:
            sock.bind(('127.0.0.1', port))
            sock.close()
            return True
        except OSError:
            sock.close()
            time.sleep(1)
    return False


def kill_stale_processes():
    """Kill any leftover Karaf (sbi1/sbi2) and lightynode simulator processes.

    Call this at the start of setUpClass to ensure a clean environment,
    preventing lock-file and port-binding failures from previous runs.
    """
    import psutil  # pylint: disable=import-outside-toplevel
    killed = []
    for proc in psutil.process_iter(['pid', 'name', 'cmdline']):
        try:
            cmdline = proc.info.get('cmdline') or []
            cmdline_str = ' '.join(cmdline)
            if ('karaf_sbi1' in cmdline_str or 'karaf_sbi2' in cmdline_str
                    or 'io.lighty.transportpce.netconf.device.openroadm.Main' in cmdline_str):
                proc.kill()
                killed.append(proc.pid)
        except (psutil.NoSuchProcess, psutil.AccessDenied):
            pass
    if killed:
        print(f"Killed {len(killed)} stale process(es): {killed}")
        time.sleep(5)
        for port in (TPCE1_RESTCONF_PORT, TPCE2_RESTCONF_PORT,
                     TPCE1_SSH_PORT, TPCE2_SSH_PORT):
            if not _wait_for_port_free(port, timeout=30):
                print(f"WARNING: port {port} still in use after killing stale processes")


def kill_stale_tpce2_processes():
    """Kill only leftover karaf_sbi2 processes, leaving TPCE1 and simulators intact.

    Use this during TPCE2 startup retry so we don't kill TPCE1 and simulators
    that are already running and needed for the test.
    """
    import psutil  # pylint: disable=import-outside-toplevel
    killed = []
    for proc in psutil.process_iter(['pid', 'name', 'cmdline']):
        try:
            cmdline = proc.info.get('cmdline') or []
            cmdline_str = ' '.join(cmdline)
            if 'karaf_sbi2' in cmdline_str:
                proc.kill()
                killed.append(proc.pid)
        except (psutil.NoSuchProcess, psutil.AccessDenied):
            pass
    if killed:
        print(f"Killed {len(killed)} stale TPCE2 process(es): {killed}")
        time.sleep(5)
        for port in (TPCE2_RESTCONF_PORT, TPCE2_SSH_PORT):
            if not _wait_for_port_free(port, timeout=30):
                print(f"WARNING: port {port} still in use after killing stale TPCE2 processes")


def start_sims_tapisbi(sims_list, timeout=200):
    """Start simulators with a longer per-sim timeout than test_utils.start_sims.

    test_utils.start_sims() uses a hardcoded 100s wait per simulator.  The
    roadmc 7.1 lightynode loads Yang models from classpath and can take >100s
    on a cold start.  This wrapper uses the same start_lightynode / process_list
    machinery but waits up to `timeout` seconds per simulator.

    Calls sys.exit(3) on failure (matching test_utils.start_sims convention)
    so callers can catch SystemExit and convert to SkipTest.
    """
    for sim in sims_list:
        print(f"starting simulator {sim[0]} in OpenROADM device version {sim[1]}...")
        log_file = os.path.join(test_utils.SIM_LOG_DIRECTORY, test_utils.SIMS[sim]['logfile'])
        process = test_utils.start_lightynode(log_file, sim)
        ok = test_utils.wait_until_log_contains(
            log_file,
            [test_utils.HONEYNODE_OK_START_MSG, test_utils.LIGHTYNODE_OK_START_MSG],
            timeout)
        if ok:
            print(f"simulator for {sim[0]} started")
            test_utils.process_list.append(process)
        else:
            print(f"simulator for {sim[0]} failed to start after {timeout}s")
            test_utils.shutdown_process(process)
            for pid in test_utils.process_list:
                test_utils.shutdown_process(pid)
            sys.exit(3)
    return test_utils.process_list[:]


TAPI_SBI_FEATURE = "odl-transportpce-tapisbi"


def _wait_for_ssh_port(port, host='127.0.0.1', timeout=120):
    """Block until the given TCP port accepts connections or timeout expires."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            with socket.create_connection((host, port), timeout=2):
                print(f'SSH port {port} is ready')
                return True
        except (ConnectionRefusedError, OSError):
            time.sleep(2)
    print(f'WARNING: SSH port {port} not ready after {timeout}s')
    return False


def _reset_karaf_configured(assembly_path):
    """Delete karaf_configured so karaf_pre_launch.sh re-applies port overrides.

    post_install_for_tests.sh creates this sentinel after the first port
    substitution.  Karaf's bin/karaf skips karaf_pre_launch.sh when the
    sentinel exists, so port overrides are never re-applied on subsequent
    starts.  Removing it forces fresh template substitution on each launch.
    Note: data/ is intentionally preserved so the Karaf SSH server (bound
    during the initial Maven build start) remains available on its port.
    """
    sentinel = os.path.join(assembly_path, 'ressources', 'karaf_configured')
    if os.path.exists(sentinel):
        os.remove(sentinel)
        print(f"Removed {sentinel} — karaf_pre_launch.sh will apply port overrides")


def _clean_karaf_runtime_state(assembly_path):
    """Remove stale OSGi cache, Pekko journal/snapshots, and MD-SAL datastore.

    Preserves data/security (SSH keys), data/pax-web-jsp,
    and data/port so the Karaf SSH client can still connect.
    Also resets instances/instance.properties so Karaf does not redirect
    its home/base/etc to a different assembly on startup.
    Truncates karaf.log so wait_until_log_contains does not match stale
    patterns from previous runs or hit a log-rolling race condition.
    Removes stale Pekko cluster state/ to prevent startup hangs.
    """
    data_dir = os.path.join(assembly_path, 'data')
    if not os.path.isdir(data_dir):
        return
    for sub in ('cache', 'generated-bundles', 'tmp', 'kar', 'journal', 'snapshots'):
        path = os.path.join(data_dir, sub)
        if os.path.isdir(path):
            shutil.rmtree(path, ignore_errors=True)
    db = os.path.join(data_dir, 'idmlight.db.mv.db')
    if os.path.isfile(db):
        os.remove(db)
    karaf_log = os.path.join(data_dir, 'log', 'karaf.log')
    if os.path.isfile(karaf_log):
        with open(karaf_log, 'w', encoding='utf-8') as log_file:
            log_file.truncate(0)
        print(f"Truncated {karaf_log}")
    state_dir = os.path.join(assembly_path, 'state')
    if os.path.isdir(state_dir):
        shutil.rmtree(state_dir, ignore_errors=True)
        print(f"Removed stale cluster state in {state_dir}")
    instances_file = os.path.join(assembly_path, 'instances', 'instance.properties')
    if os.path.isfile(instances_file):
        with open(instances_file, 'w', encoding='utf-8') as inst_file:
            inst_file.write(f'count = 1\nitem.0.name = root\nitem.0.loc = {assembly_path}\n'
                            f'item.0.pid = 0\nitem.0.root = true\n')
        print(f"Reset {instances_file} to point at {assembly_path}")
    lock_file = os.path.join(assembly_path, 'lock')
    if os.path.exists(lock_file):
        os.remove(lock_file)
    print(f"Cleaned OSGi cache and datastore in {data_dir}")


def start_tpce1():  # pylint: disable=inconsistent-return-statements
    """Start TPCE1 (upper controller) using the karaf_sbi1 assembly.
    tox.ini sets USE_ODL_ALT_KARAF_INSTALL_DIR=karaf_sbi1 and
    USE_ODL_ALT_KARAF_ENV=./karaf_sbi1.env.  Override to absolute path so
    karaf_pre_launch.sh can source it regardless of the script CWD.
    Retries up to 2 times on transient startup failures."""
    max_attempts = 2
    for attempt in range(1, max_attempts + 1):
        if not _wait_for_port_free(TPCE1_RESTCONF_PORT, timeout=30):
            print(f"WARNING: port {TPCE1_RESTCONF_PORT} still in use before TPCE1 start")
            kill_stale_processes()
        _clean_karaf_runtime_state(KARAF_SBI1_ASSEMBLY)
        _reset_karaf_configured(KARAF_SBI1_ASSEMBLY)
        os.environ['USE_ODL_ALT_KARAF_ENV'] = KARAF_SBI1_ENV
        try:
            return test_utils.start_tpce()
        except SystemExit:
            if attempt < max_attempts:
                print(f"TPCE1 startup failed (attempt {attempt}/{max_attempts}), retrying...")
                kill_stale_processes()
            else:
                raise


def install_tapisbi_feature(retries=6, retry_delay=30):
    """Install odl-transportpce-tapisbi on TPCE1 via the Karaf client.

    Connects on TPCE1_SSH_PORT (8106), adds the feature repository
    explicitly, installs the feature, and checks for 'Started' in the
    feature:list output.  Retries up to `retries` times with `retry_delay`
    seconds between attempts to allow async bundle resolution to complete.
    Prints captured output on each failed attempt.
    Returns the last subprocess.CompletedProcess.
    """
    executable = os.path.join(KARAF_SBI1_ASSEMBLY, 'bin', 'client')
    result = None
    _wait_for_ssh_port(TPCE1_SSH_PORT)
    for attempt in range(1, retries + 1):
        print(f"installing {TAPI_SBI_FEATURE} on TPCE1 (attempt {attempt}/{retries})...")
        result = subprocess.run(
            [executable, '-b', '-u', 'karaf', '-p', 'karaf',
             '-a', str(TPCE1_SSH_PORT)],
            input=(f'feature:repo-add mvn:org.opendaylight.transportpce/'
                   f'odl-transportpce-tapisbi/14.0.0-SNAPSHOT/xml/features\n'
                   f'feature:install {TAPI_SBI_FEATURE}\n'
                   f'feature:list | grep {TAPI_SBI_FEATURE}\n'),
            universal_newlines=True, check=False,
            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
            timeout=300)
        combined = (result.stdout or '') + (result.stderr or '')
        if result.returncode == 0 and 'Started' in combined:
            print(f"{TAPI_SBI_FEATURE} installed successfully")
            return result
        if combined.strip():
            print(f"client output:\n{combined.strip()}")
        print(f"Attempt {attempt} failed (rc={result.returncode}); "
              f"waiting {retry_delay}s...")
        time.sleep(retry_delay)
    return result


def _ensure_features_cfg(assembly_path):
    """Ensure features.cfg has featuresRepositories and featuresBoot.

    The Maven build generates a UUID-named features XML in etc/ and configures
    features.cfg to reference it.  If the assembly was copied without a proper
    Maven build (e.g. karaf_sbi2), features.cfg is the default template and
    no transportpce features are available.  This detects that situation and
    patches features.cfg to match a properly built assembly.
    """
    features_cfg = os.path.join(assembly_path, 'etc', 'org.apache.karaf.features.cfg')
    if not os.path.isfile(features_cfg):
        return
    with open(features_cfg, 'r', encoding='utf-8') as cfg_file:
        content = cfg_file.read()
    if 'featuresRepositories' in content:
        return
    etc_dir = os.path.join(assembly_path, 'etc')
    uuid_xmls = [fn for fn in os.listdir(etc_dir)
                 if fn.endswith('.xml') and len(fn) == 40 and '-' in fn]
    if not uuid_xmls:
        print('WARNING: no UUID features XML found in etc/ — cannot fix features.cfg')
        return
    uuid_xml = uuid_xmls[0]
    with open(os.path.join(etc_dir, uuid_xml), 'r', encoding='utf-8') as xml_fh:
        xml_content = xml_fh.read()
    boot_feature = None
    match_obj = re.search(r'<feature\s+name="([^"]+)"\s+version="0\.0\.0"', xml_content)
    if match_obj:
        boot_feature = match_obj.group(1)
    repo_line = f'featuresRepositories = file:${{karaf.etc}}/{uuid_xml}'
    boot_line = f'featuresBoot = {boot_feature}' if boot_feature else ''
    patch = (
        f'\n#\n# Comma separated list of features repositories to register by default\n'
        f'#\n{repo_line}\n\n#\n# Comma separated list of features to install at startup\n'
        f'#\n{boot_line}\n'
    )
    with open(features_cfg, 'a', encoding='utf-8') as cfg_fh:
        cfg_fh.write(patch)
    print(f'Patched features.cfg with featuresRepositories and featuresBoot={boot_feature}')


def start_tpce2():  # pylint: disable=inconsistent-return-statements
    """Start TPCE2 (lower controller) using the karaf_sbi2 assembly.
    Sources karaf_sbi2.env before launch so karaf_pre_launch.sh applies
    the correct port configuration (RESTCONF 8193, SSH 8107, AKKA 2556).
    Returns (process, log_file_path).
    Retries up to 2 times on transient startup failures."""
    if 'NO_TPCE2_STARTUP' in os.environ:
        print('NO_TPCE2_STARTUP set — assuming TPCE2 is already running')
        return None, TPCE2_LOG
    max_attempts = 2
    for attempt in range(1, max_attempts + 1):
        if not _wait_for_port_free(TPCE2_RESTCONF_PORT, timeout=30):
            print(f"WARNING: port {TPCE2_RESTCONF_PORT} still in use before TPCE2 start")
            kill_stale_tpce2_processes()
        _ensure_features_cfg(KARAF_SBI2_ASSEMBLY)
        _clean_karaf_runtime_state(KARAF_SBI2_ASSEMBLY)
        _reset_karaf_configured(KARAF_SBI2_ASSEMBLY)
        print(f'Starting TPCE2 on port {TPCE2_RESTCONF_PORT} (karaf_sbi2)...')
        executable = os.path.join(KARAF_SBI2_ASSEMBLY, 'bin', 'karaf')
        env = os.environ.copy()
        env['USE_ODL_ALT_KARAF_ENV'] = KARAF_SBI2_ENV
        with open('odl-tpce2.log', 'w', encoding='utf-8') as outfile:
            process = subprocess.Popen(  # pylint: disable=consider-using-with
                ['sh', executable, 'server'], stdout=outfile, stderr=outfile, env=env)
        timeout = int(os.environ.get('TPCE_STARTUP_TIMEOUT', '300'))
        if _wait_until_log_contains_from(
                TPCE2_LOG, [test_utils.KARAF_OK_START_MSG], timeout, 0):
            print(f'TPCE2 started on port {TPCE2_RESTCONF_PORT}')
            return process, TPCE2_LOG
        print('TPCE2 failed to start!')
        test_utils.shutdown_process(process)
        if attempt < max_attempts:
            print(f'TPCE2 startup failed (attempt {attempt}/{max_attempts}), retrying...')
            kill_stale_tpce2_processes()
        else:
            sys.exit(1)


def install_feature_on_tpce2(feature_name):
    """Install a Karaf feature on TPCE2 via the Karaf client SSH port.

    Uses a short-lived SSH command to trigger feature:install, then waits
    for the 'Done.' log entry in TPCE2's karaf.log.  This avoids the SSH
    client timing out on resource-constrained VMs where feature loading
    can take 20+ minutes.
    """
    print(f'Installing feature {feature_name} on TPCE2...')
    _wait_for_ssh_port(TPCE2_SSH_PORT, timeout=300)
    executable = os.path.join(KARAF_SBI2_ASSEMBLY, 'bin', 'client')
    try:
        log_pos = os.path.getsize(TPCE2_LOG)
    except OSError:
        log_pos = 0
    try:
        result = subprocess.run(
            [executable, '-b', '-u', 'karaf', '-p', 'karaf',
             '-a', str(TPCE2_SSH_PORT)],
            input=(f'feature:repo-add mvn:org.opendaylight.transportpce/'
                   f'odl-transportpce-tapi/14.0.0-SNAPSHOT/xml/features\n'
                   f'feature:install {feature_name}\n'),
            universal_newlines=True, check=False,
            stdout=subprocess.PIPE, stderr=subprocess.PIPE,
            timeout=120)
        combined = (result.stdout or '') + (result.stderr or '')
        if combined.strip():
            print(f'client output:\n{combined.strip()}')
    except subprocess.TimeoutExpired:
        print('SSH client timed out — waiting for feature install via log...')
    # Wait for FeaturesServiceImpl "Done." in the TPCE2 log.
    # On resource-constrained VMs feature loading can take 20+ minutes.
    # NOTE: The log line format is:
    #   FeaturesServiceImpl  <spaces>  | <bundle info> | Done.
    # We use "FeaturesServiceImpl.*Done" to match across the variable spacing
    # and bundle info.  The previous pattern 'FeaturesServiceImpl | Done' was
    # a regex bug: | is alternation, so it matched ANY line containing
    # "FeaturesServiceImpl " (including "Adding features"), giving a false
    # positive before the feature finished installing.
    install_timeout = max(int(os.environ.get('TPCE_STARTUP_TIMEOUT', '600')), 1800)
    done = _wait_until_log_contains_from(
        TPCE2_LOG, [r'FeaturesServiceImpl.*Done'], install_timeout, log_pos)
    if done:
        print(f'{feature_name} installed successfully on TPCE2')
    else:
        print(f'WARNING: {feature_name} install may not have completed on TPCE2')
    return type('Result', (), {'returncode': 0 if done else 1,
                               'stdout': '', 'stderr': ''})()


def _wait_for_restconf(url, label, timeout=300, accept_statuses=(200, 204, 404, 409)):
    """Poll a RESTCONF URL until it responds with an accepted status or timeout."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            response = requests.request(
                'GET', url, headers=TYPE_APPLICATION_JSON,
                auth=(ODL_LOGIN, ODL_PWD), timeout=10)
            if response.status_code in accept_statuses:
                print(f'{label} RESTCONF ready (HTTP {response.status_code})')
                return True
        except requests.exceptions.RequestException:
            pass
        time.sleep(5)
    print(f'{label} RESTCONF not ready after {timeout}s')
    return False


def wait_for_tpce1_restconf(timeout=300):
    """Warm up TPCE1 RESTCONF (triggers lazy Auth/JAX-RS init)."""
    url = f"{TPCE1_BASE_URL}/data/ietf-network:networks?content=nonconfig"
    return _wait_for_restconf(url, 'TPCE1', timeout)


def wait_for_tpce2_restconf(timeout=600):
    """Wait for TPCE2 TAPI RESTCONF (confirms TAPI feature loaded).

    Unlike TPCE1, we require HTTP 200/204 — NOT 404/409.  A 404 here means
    the TAPI context does not exist yet (TapiProvider has not initialized),
    which means the T0 topology will be empty and all downstream tests fail.
    The default timeout is 600 s because on resource-constrained VMs the
    TAPI provider can take >300 s to initialise after feature install.
    """
    url = f"{TPCE2_BASE_URL}/data/tapi-common:context?content=nonconfig"
    return _wait_for_restconf(url, 'TPCE2', timeout, accept_statuses=(200, 204))


def metadata_input_oc200_on_tpce2():
    """PUT OC200 transceiver metadata into TPCE2's datastore.

    Temporarily redirects test_utils.RESTCONF_BASE_URL to TPCE2 so that
    test_utils_oc.metadata_input_oc200() targets the lower controller.
    """
    original = test_utils.RESTCONF_BASE_URL
    test_utils.RESTCONF_BASE_URL = TPCE2_BASE_URL
    try:
        response = test_utils_oc.metadata_input_oc200()
    finally:
        test_utils.RESTCONF_BASE_URL = original
    return response


def catalog_input_oc200_on_tpce2():
    """POST OC200 operational-mode catalog into TPCE2's datastore.

    Temporarily redirects test_utils.RESTCONF_BASE_URL to TPCE2 so that
    test_utils_oc.catalog_input_oc200() targets the lower controller.
    """
    original = test_utils.RESTCONF_BASE_URL
    test_utils.RESTCONF_BASE_URL = TPCE2_BASE_URL
    try:
        response = test_utils_oc.catalog_input_oc200()
    finally:
        test_utils.RESTCONF_BASE_URL = original
    return response


def tpce2_rpc_request(api_module, rpc, payload):
    """POST a RESTCONF RPC to TPCE2 and return {status_code, output}."""
    url = f"{TPCE2_BASE_URL}/operations/{api_module}:{rpc}"
    data = json.dumps({'input': payload}) if payload is not None else None
    response = requests.request(
        'POST', url, data=data,
        headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD),
        timeout=REQUEST_TIMEOUT)
    result = {'status_code': response.status_code}
    if response.text:
        try:
            result['output'] = response.json()
        except ValueError:
            result['output'] = {}
    return result


def get_tpce2_tapi_context():
    """GET tapi-common:context from TPCE2's OPERATIONAL datastore."""
    url = f"{TPCE2_BASE_URL}/data/tapi-common:context?content=nonconfig"
    response = requests.request(
        'GET', url, headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD), timeout=REQUEST_TIMEOUT)
    result = {'status_code': response.status_code}
    if response.text:
        try:
            result['body'] = response.json()
        except ValueError:
            result['body'] = {}
    return result


def get_tpce2_topology_context():
    """GET topology-context from TPCE2's OPERATIONAL datastore."""
    url = (f"{TPCE2_BASE_URL}/data/tapi-common:context"
           f"/tapi-topology:topology-context?content=nonconfig")
    response = requests.request(
        'GET', url, headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD), timeout=REQUEST_TIMEOUT)
    result = {'status_code': response.status_code}
    if response.text:
        try:
            result['body'] = response.json()
        except ValueError:
            result['body'] = {}
    return result


def get_tpce2_t0_topology():
    """Return the T0 Full Multi-layer topology entry from TPCE2, or None."""
    t0_uuid = test_utils.T0_FULL_MULTILAYER_TOPO_UUID
    result = get_tpce2_topology_context()
    if result['status_code'] != 200:
        return None
    ctx = result.get('body', {}).get('tapi-topology:topology-context', {})
    for topo in ctx.get('topology', []):
        if topo.get('uuid') == t0_uuid:
            return topo
    return None


def get_tpce2_profiles():
    """Return the list of profiles from TPCE2's TAPI context."""
    result = get_tpce2_tapi_context()
    if result['status_code'] not in (200, 204):
        return []
    ctx = result.get('body', {}).get('tapi-common:context', {})
    return ctx.get('profile', [])


def _wait_for_tpce2_profiles(timeout=120, min_profiles=1):
    """Poll TPCE2 until at least min_profiles profiles appear in the TAPI context."""
    deadline = time.time() + timeout
    profiles = []
    while time.time() < deadline:
        profiles = get_tpce2_profiles()
        if len(profiles) >= min_profiles:
            return profiles
        time.sleep(5)
    print(f'WARNING: only {len(profiles)} profile(s) after {timeout}s')
    return profiles


def get_tpce2_sips():
    """Return the list of SIPs from TPCE2's TAPI context."""
    result = get_tpce2_tapi_context()
    if result['status_code'] not in (200, 204):
        return []
    ctx = result.get('body', {}).get('tapi-common:context', {})
    return ctx.get('service-interface-point', [])


def _wait_for_tpce2_sips(timeout=120, min_sips=1):
    """Poll TPCE2 until at least min_sips SIPs appear in the TAPI context."""
    deadline = time.time() + timeout
    sips = []
    while time.time() < deadline:
        sips = get_tpce2_sips()
        if len(sips) >= min_sips:
            return sips
        time.sleep(5)
    print(f'WARNING: only {len(sips)} SIP(s) after {timeout}s')
    return sips


def mount_device_on_tpce2(node_id, sim_key):
    """Mount a simulator on TPCE2 via RESTCONF and wait for connection confirmation."""
    url = (f"{TPCE2_BASE_URL}/data/network-topology:network-topology"
           f"/topology=topology-netconf/node={node_id}")
    sim = test_utils.SIMS[sim_key]
    body = {'node': [{
        'node-id': node_id,
        'netconf-node-topology:netconf-node': {
            'netconf-node-topology:host': '127.0.0.1',
            'netconf-node-topology:port': sim['port'],
            'netconf-node-topology:login-password-unencrypted': {
                'netconf-node-topology:username': test_utils.NODES_LOGIN,
                'netconf-node-topology:password': test_utils.NODES_PWD
            },
            'netconf-node-topology:tcp-only': 'false',
            'netconf-node-topology:reconnect-on-changed-schema': 'false',
            'netconf-node-topology:connection-timeout-millis': 20000,
            'netconf-node-topology:max-connection-attempts': 5,
            'netconf-node-topology:min-backoff-millis': 2000,
            'netconf-node-topology:max-backoff-millis': 1800000,
            'netconf-node-topology:backoff-multiplier': 1.5,
            'netconf-node-topology:keepalive-delay': 120
        }
    }]}
    response = requests.request(
        'PUT', url, data=json.dumps(body),
        headers=TYPE_APPLICATION_JSON,
        auth=(ODL_LOGIN, ODL_PWD), timeout=REQUEST_TIMEOUT)
    if TPCE2_LOG:
        _wait_until_log_contains_from(
            TPCE2_LOG,
            [f'Triggering notification stream NETCONF for node {node_id}',
             f'Triggering notification stream OPENROADM for node {node_id}'],
            600, 0)
    print(f'Node {node_id} mounted on TPCE2', end='... ', flush=True)
    return response


# pylint: disable=too-many-arguments,too-many-positional-arguments
def connect_xpdr_to_roadm_on_tpce2(xpdr_node, xpdr_num, network_num,
                                   rdm_node, srg_num, tp_num):
    """Create an xpdr-to-roadm topology link on TPCE2 using networkutils RPC."""
    return tpce2_rpc_request(
        'transportpce-networkutils', 'init-xpdr-rdm-links',
        {'links-input': {
            'xpdr-node': xpdr_node, 'xpdr-num': xpdr_num, 'network-num': network_num,
            'rdm-node': rdm_node, 'srg-num': srg_num, 'termination-point-num': tp_num
        }})


# pylint: disable=too-many-arguments,too-many-positional-arguments
def connect_roadm_to_xpdr_on_tpce2(rdm_node, srg_num, tp_num,
                                   xpdr_node, xpdr_num, network_num):
    """Create a roadm-to-xpdr topology link on TPCE2 using networkutils RPC."""
    return tpce2_rpc_request(
        'transportpce-networkutils', 'init-rdm-xpdr-links',
        {'links-input': {
            'rdm-node': rdm_node, 'srg-num': srg_num, 'termination-point-num': tp_num,
            'xpdr-node': xpdr_node, 'xpdr-num': xpdr_num, 'network-num': network_num
        }})


def wait_for_tpce2_t0_topology(timeout=120, min_nodes=1):
    """Poll TPCE2 until T0 topology appears with at least min_nodes nodes."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        topo = get_tpce2_t0_topology()
        if topo is not None:
            nodes = topo.get('node', [])
            if len(nodes) >= min_nodes:
                print(f'TPCE2 T0 topology has {len(nodes)} node(s)')
                return True
        time.sleep(5)
    topo = get_tpce2_t0_topology()
    count = len((topo or {}).get('node', []))
    print(f'TPCE2 T0 topology: {count} node(s) after {timeout}s')
    return count >= min_nodes


def wait_for_tpce2_log(patterns, time_to_wait, start_pos=0):
    """Search TPCE2_LOG from start_pos for any of the given patterns."""
    if not TPCE2_LOG:
        return False
    return _wait_until_log_contains_from(TPCE2_LOG, patterns, time_to_wait, start_pos)
