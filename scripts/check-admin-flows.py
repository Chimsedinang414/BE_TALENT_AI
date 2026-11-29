"""Exercise real admin BFF/gateway flows, keeping credentials and tokens private.

Run with --write-test to provision isolated candidate/recruiter fixtures and test
catalog CRUD, report handling and company/document rejection. Only catalog rows
created by this run are deleted. Test accounts/company/reports are retained in
development databases because their services expose no delete API; reruns reuse
the Git-ignored .env.admin-test.local credentials and fixture IDs.
"""
import argparse
import base64
import http.cookiejar
import json
from pathlib import Path
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[1]


class CheckFailure(Exception):
    pass


class Blocked(CheckFailure):
    pass


def read_env(path):
    if not path.exists():
        return {}
    return {key.strip(): value.strip().strip('"\'') for line in path.read_text(encoding='utf-8-sig').splitlines()
            if line.strip() and not line.lstrip().startswith('#') and '=' in line for key, value in [line.split('=', 1)]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gateway', default='http://localhost:' + read_env(ROOT / '.env').get('GATEWAY_PORT', '8000'))
    parser.add_argument('--frontend', default='http://localhost:3000')
    parser.add_argument('--write-test', action='store_true')
    parser.add_argument('--orders-only', action='store_true', help='Rerun admin/recruiter order checks using existing private fixtures')
    parser.add_argument('--followup', action='store_true', help='Retest repaired industries/company rejection and provision an unpaid fixture order')
    parser.add_argument('--catalog-only', choices=('positions', 'industries', 'skills'), help='Retest one real catalog without other fixtures')
    args = parser.parse_args()
    gateway, frontend = args.gateway.rstrip('/'), args.frontend.rstrip('/')
    admin = read_env(ROOT / '.env.admin.local')
    fixture_path = ROOT / '.env.admin-test.local'
    fixtures = read_env(fixture_path)
    results, sessions, created_rows = [], [], []
    jars = {}
    last_call = 0

    def save_fixtures():
        fixture_path.write_text('# Generated integration fixtures. Never commit or share.\n' + ''.join(f'{key}={value}\n' for key, value in fixtures.items()), encoding='utf-8')

    def call(label, path, expected=200, method='GET', data=None, role=None, bff=False, csrf=True, raw=None, content_type=None):
        nonlocal last_call
        # BFF also authenticates through gateway; avoid overwhelming the local limiter.
        elapsed = time.monotonic() - last_call
        if elapsed < 1.1:
            time.sleep(1.1 - elapsed)
        url = (frontend + '/api/bff/' if bff else gateway + '/api/v1/') + path
        headers = {'Accept': 'application/json'}
        if role and not bff:
            headers['Authorization'] = 'Bearer ' + jars[role]['tokens']['accessToken']
        if bff and method != 'GET':
            headers['Origin'] = frontend
            if role and csrf:
                headers['X-CSRF-Token'] = jars[role].get('csrf', '')
        payload = raw
        if data is not None:
            payload = json.dumps(data).encode()
            headers['Content-Type'] = 'application/json'
        if content_type:
            headers['Content-Type'] = content_type
        opener = jars[role]['opener'] if bff and role else urllib.request.build_opener()
        request = urllib.request.Request(url, data=payload, headers=headers, method=method)
        try:
            with opener.open(request, timeout=45) as response:
                status, body, response_headers = response.status, response.read(), response.headers
        except urllib.error.HTTPError as error:
            status, body, response_headers = error.code, error.read(), error.headers
        last_call = time.monotonic()
        print(f'  {label}: HTTP {status}', flush=True)
        accepted = expected if isinstance(expected, tuple) else (expected,)
        if status not in accepted:
            code = 'unknown'
            try:
                item = json.loads(body)
                code = item.get('error', {}).get('code', item.get('code', 'unknown'))
            except (ValueError, AttributeError):
                pass
            if status == 503 and code == 'FILE_STORAGE_UNAVAILABLE':
                raise Blocked('Cloud file storage is unavailable; backend refused to save a fake document.')
            raise CheckFailure(f'{label}: expected {accepted}; got HTTP {status}, code={code}')
        if response_headers.get_content_type() != 'application/json':
            return body
        return json.loads(body) if body else None

    def ensure(condition, message):
        if not condition:
            raise CheckFailure(message)

    def check(name, action):
        print(name, flush=True)
        try:
            action()
            result = {'flow': name, 'status': 'PASS', 'environment': 'real gateway + BFF'}
        except Blocked as failure:
            result = {'flow': name, 'status': 'BLOCKED', 'reason': str(failure)}
        except (CheckFailure, urllib.error.URLError, TimeoutError, ValueError, KeyError) as failure:
            reason = str(failure) if isinstance(failure, CheckFailure) else type(failure).__name__
            result = {'flow': name, 'status': 'FAIL', 'reason': reason}
        print(f'  => {result["status"]}' + (': ' + result['reason'] if 'reason' in result else ''), flush=True)
        results.append(result)

    def login(role, email, password):
        response = call(role + ' gateway login', 'auth/login', method='POST', data={'email': email, 'password': password})
        jars[role] = {'tokens': response['data']['tokens'], 'opener': urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))}
        sessions.append(role)
        session = call(role + ' BFF login', 'auth/login', method='POST', data={'email': email, 'password': password, 'role': role}, role=role, bff=True, csrf=False)
        ensure(session['user']['role'] == role, 'Incorrect role in BFF session')
        jars[role]['csrf'] = call(role + ' CSRF', 'auth/csrf', role=role, bff=True)['csrfToken']

    def setup_admin():
        login('admin', admin['ADMIN_DEV_EMAIL'], admin['ADMIN_DEV_PASSWORD'])
        call('ADMIN authorization', 'auth/admin-dashboard', role='admin')

    def integration_read():
        settings = call('Integration capabilities', 'admin/integration', role='admin', bff=True)
        ensure(settings['orders'] == 'real', 'Restart frontend with ADMIN_DATA_MODE=real')
        for path in ('admin/users', 'admin/jobs', 'admin/system-logs', 'admin/stats/applications'):
            call('Unavailable ' + path, path, 503, role='admin', bff=True)
        call('Unavailable locations', 'admin/catalog/locations', 503, role='admin', bff=True)
        for area in ('users', 'jobs'):
            ensure(next(item for item in settings['areas'] if item['area'] == area)['state'] == 'unavailable', 'Missing API was represented as live data')

    def read_companies():
        listing = call('Company list', 'admin/companies?page=1&pageSize=20', role='admin', bff=True)
        raw = call('Gateway company list', 'admin/companies?page=0&size=20', role='admin')
        ensure(listing['meta']['totalItems'] == raw['data']['totalElements'], 'Company totals differ')
        if listing['items']:
            company_id = listing['items'][0]['id']
            detail = call('Company detail/documents', 'admin/companies/' + company_id, role='admin', bff=True)
            ensure(detail['id'] == company_id, 'Company detail ID differs')

    def dashboard():
        call('Overview', 'admin/stats/overview', role='admin', bff=True)
        call('Company timeseries', 'admin/stats/timeseries?metric=new_companies&interval=day&from=2026-01-01&to=2026-12-31', role='admin', bff=True)
        call('Dated dashboard activity', 'admin/activity-logs?pageSize=5&from=2026-01-01T00:00:00%2B07:00&to=2026-12-31T23:59:59%2B07:00', role='admin', bff=True)
        logs = call('Admin activity', 'admin/activity-logs?role=admin&pageSize=100', role='admin', bff=True)
        ensure(all(item['actorRole'] == 'admin' for item in logs['items']), 'Incorrect audit role mapping')

    def read_orders():
        listing = call('Order list', 'admin/orders?page=1&pageSize=20', role='admin', bff=True)
        raw = call('Gateway order list', 'admin/orders?page=0&size=20', role='admin')
        ensure(listing['meta']['totalItems'] == raw['totalElements'], 'Order totals differ')
        for status in ('PENDING', 'PAID', 'CANCELLED', 'FAILED', 'EXPIRED'):
            page = call('Orders ' + status, 'admin/orders?status=' + status, role='admin', bff=True)
            ensure(all(item['status'] == status for item in page['items']), 'Order status filter was not applied')
        if listing['items']:
            order_id = listing['items'][0]['id']
            detail = call('Order detail', 'admin/orders/' + order_id, role='admin', bff=True)
            ensure(detail['id'] == order_id and 'paymentUrl' not in detail and 'qrCodeUrl' not in detail, 'Unsafe or incorrect order detail')
        else:
            raise Blocked('Order list/filters passed; detail has no fixture order. No payment was created.')

    def catalog(type):
        root = 'admin/catalog/' + type
        name = 'Integration ' + uuid.uuid4().hex[:12]
        value = {'name': name, 'isActive': True}
        if type != 'skills':
            value['description'] = 'Disposable integration test'
        pending_key = 'TEST_PENDING_' + type.upper() + '_NAME'
        fixtures[pending_key] = name
        save_fixtures()
        item = call('Create ' + type, root, 201, 'POST', value, role='admin', bff=True)
        item_id = item['id']
        created_rows.append((type, item_id))
        try:
            call('Missing CSRF is rejected', root + '/' + item_id, 403, 'PUT', value, role='admin', bff=True, csrf=False)
            call('Duplicate is rejected', root, 409, 'POST', value, role='admin', bff=True)
            listing = call('Reload created row', root + '?' + urllib.parse.urlencode({'q': name, 'pageSize': 100}), role='admin', bff=True)
            ensure(any(row['id'] == item_id and row['name'] == name for row in listing['items']), 'Created row did not persist')
            updated = {**value, 'name': name + ' updated'}
            call('Update ' + type, root + '/' + item_id, 200, 'PUT', updated, role='admin', bff=True)
            listing = call('Reload updated row', root + '?' + urllib.parse.urlencode({'q': name, 'pageSize': 100}), role='admin', bff=True)
            ensure(any(row['id'] == item_id and row['name'] == updated['name'] for row in listing['items']), 'Updated row did not persist')
            upstream = {'positions': 'admin/job-categories', 'industries': 'admin/industries', 'skills': 'skills'}[type]
            raw = call('Gateway persisted detail', upstream + '/' + item_id, role='admin')['data']
            ensure((raw.get('name') or raw.get('categoryName') or raw.get('skillName')) == updated['name'], 'Gateway differs after update')
        finally:
            call('Delete only created ' + type, root + '/' + item_id, 204, 'DELETE', role='admin', bff=True)
            created_rows.remove((type, item_id))
            fixtures.pop(pending_key, None)
            save_fixtures()
        upstream = {'positions': 'admin/job-categories', 'industries': 'admin/industries', 'skills': 'skills'}[type]
        call('Gateway confirms deletion', upstream + '/' + item_id, 404, role='admin')

    def cleanup_catalog_intents():
        for type in ('positions', 'industries', 'skills'):
            key = 'TEST_PENDING_' + type.upper() + '_NAME'
            if key not in fixtures:
                continue
            root = 'admin/catalog/' + type
            listing = call('Find exact prior test intent', root + '?' + urllib.parse.urlencode({'q': fixtures[key], 'pageSize': 100}), role='admin', bff=True)
            for row in listing['items']:
                if row['name'] == fixtures[key] or row['name'] == fixtures[key] + ' updated':
                    call('Remove only prior recorded test fixture', root + '/' + row['id'], 204, 'DELETE', role='admin', bff=True)
            fixtures.pop(key, None)
            save_fixtures()

    def provision(role):
        prefix = 'TEST_' + role.upper()
        if prefix + '_EMAIL' not in fixtures:
            fixtures[prefix + '_EMAIL'] = f'integration.{role}.{uuid.uuid4().hex[:12]}@talentai.test'
            fixtures[prefix + '_PASSWORD'] = 'TestA1!' + secrets.token_urlsafe(24)
            save_fixtures()
        account = {'email': fixtures[prefix + '_EMAIL'], 'password': fixtures[prefix + '_PASSWORD'], 'displayName': 'Integration ' + role, 'role': role.upper()}
        call('Provision isolated ' + role, 'auth/register', (201, 409), 'POST', account)
        login(role, account['email'], account['password'])

    def regular_denied():
        for role in ('candidate', 'recruiter'):
            for path in ('admin/companies', 'admin/reports', 'admin/audit-logs', 'admin/job-categories', 'admin/industries', 'admin/orders'):
                call(role + ' denied gateway ' + path, path, 403, role=role)
            for path in ('admin/users', 'admin/jobs', 'admin/companies', 'admin/violation-reports', 'admin/catalog/positions', 'admin/catalog/industries', 'admin/catalog/skills', 'admin/orders', 'admin/integration', 'admin/stats/overview'):
                call(role + ' denied BFF ' + path, path, 403, role=role, bff=True)
            call(role + ' cannot create catalog', 'admin/catalog/skills', 403, 'POST', {'name': 'Forbidden', 'isActive': True}, role=role, bff=True)
            call(role + ' cannot create skill upstream', 'skills', 403, 'POST', {'skillName': 'Forbidden'}, role=role)

    def order_fixture():
        # VietQR only constructs a local link in this backend. Do not open it,
        # submit payment, send a webhook, or change a real user's order.
        if 'TEST_ORDER_ID' not in fixtures:
            value = {'itemType': 'CV_VIEW_CREDITS', 'itemId': 'CREDIT_10', 'paymentMethod': 'VIETQR',
                     'description': 'Integration fixture only - do not pay', 'returnUrl': frontend + '/admin/payments', 'cancelUrl': frontend + '/admin/payments'}
            order = call('Create unpaid fixture order', 'orders', 201, 'POST', value, role='recruiter')
            fixtures['TEST_ORDER_ID'] = order['orderId']
            save_fixtures()
        order_id = fixtures['TEST_ORDER_ID']
        try:
            detail = call('Read actual fixture order detail', 'admin/orders/' + order_id, role='admin', bff=True)
            ensure(detail['id'] == order_id and detail['description'] == 'Integration fixture only - do not pay', 'Fixture order identity differs')
        finally:
            order = call('Read fixture order before cleanup', 'orders/' + order_id, role='recruiter')
            if order['status'] == 'PENDING':
                call('Cancel only unpaid fixture order', 'orders/' + order_id + '/cancel', method='POST', role='recruiter')
        detail = call('Reload cancelled fixture order', 'admin/orders/' + order_id, role='admin', bff=True)
        ensure(detail['status'] == 'CANCELLED', 'Fixture order cleanup did not persist')
        if jars.get('candidate', {}).get('csrf'):
            call('Candidate denied order detail at BFF', 'admin/orders/' + order_id, 403, role='candidate', bff=True)

    def fixture_company():
        current = call('Read fixture company', 'recruiter/company', (200, 404), role='recruiter')
        if current and current.get('data', {}).get('id'):
            fixtures['TEST_COMPANY_ID'] = current['data']['id']
            save_fixtures()
            return
        company = {'name': 'Integration Test ' + uuid.uuid4().hex[:10], 'description': 'Synthetic company for API integration tests only; not a real business.', 'taxCode': 'DEMO-' + uuid.uuid4().hex[:12], 'contactEmail': fixtures['TEST_RECRUITER_EMAIL']}
        result = call('Create isolated company', 'recruiter/company', method='PUT', data=company, role='recruiter')
        fixtures['TEST_COMPANY_ID'] = result['data']['id']
        save_fixtures()

    def reports():
        company_id = fixtures['TEST_COMPANY_ID']
        for final_status in ('RESOLVED', 'DISMISSED'):
            key = 'TEST_REPORT_' + final_status
            if key not in fixtures:
                result = call('Create synthetic report', 'reports/companies', 201, 'POST', {'targetId': company_id, 'targetTitle': 'Integration test fixture only', 'reason': 'OTHER', 'description': 'Synthetic test report. No allegation against a real business.'}, role='candidate')
                fixtures[key] = result['data']['id']
                save_fixtures()
            report_id = fixtures[key]
            path = 'admin/violation-reports/' + report_id
            call('Report detail', path, role='admin', bff=True)
            call('Report update without CSRF', path, 403, 'PATCH', {'status': 'INVESTIGATING'}, role='admin', bff=True, csrf=False)
            for status in ('INVESTIGATING', final_status):
                note = 'Integration test: ' + status
                call('Report ' + status, path, 204, 'PATCH', {'status': status, 'adminNote': note}, role='admin', bff=True)
                reload = call('Reload report after write', path, role='admin', bff=True)
                direct = call('Read report persisted at gateway', 'admin/reports/' + report_id, role='admin')['data']
                ensure(reload['status'] == status and direct['status'] == status and direct['adminNote'] == note, 'Report update did not persist')

    def documents():
        company_id = fixtures['TEST_COMPANY_ID']
        png = base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a4d8AAAAASUVORK5CYII=')
        boundary = 'Integration' + uuid.uuid4().hex
        payload = (f'--{boundary}\r\nContent-Disposition: form-data; name="documentType"\r\n\r\nOTHER\r\n--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="integration-test-not-legal-document.png"\r\nContent-Type: image/png\r\n\r\n'.encode() + png + f'\r\n--{boundary}--\r\n'.encode())
        uploaded = call('Upload synthetic document', 'recruiter/company/documents', 201, 'POST', role='recruiter', raw=payload, content_type='multipart/form-data; boundary=' + boundary)['data']
        document_id = uploaded['id']
        fixtures['TEST_DOCUMENT_ID'] = document_id
        save_fixtures()
        root = f'admin/companies/{company_id}'
        content = call('Read actual stored file through BFF', root + '/documents/' + document_id, role='admin', bff=True)
        ensure(isinstance(content, bytes) and len(content) > 0, 'File storage returned no bytes')
        for status in ('verified', 'rejected'):
            call('Document ' + status, root + '/documents/' + document_id + '/verification', method='PATCH', data={'status': status, 'rejectionReason': 'Synthetic integration test file; not a legal document.'}, role='admin', bff=True)
            detail = call('Reload company documents', root, role='admin', bff=True)
            ensure(any(row['id'] == document_id and row['status'] == status for row in detail['verificationDocuments']), 'Document decision did not persist')
        call('Delete only synthetic rejected document', 'recruiter/company/documents/' + document_id, method='DELETE', role='recruiter')
        fixtures.pop('TEST_DOCUMENT_ID', None)
        save_fixtures()

    def reject_company():
        company = call('Fixture company state', 'recruiter/company', role='recruiter')['data']
        if company['verificationStatus'] in ('UNVERIFIED', 'REJECTED'):
            call('Submit fixture for verification', 'recruiter/company/verification', method='POST', role='recruiter')
        company_id = fixtures['TEST_COMPANY_ID']
        root = 'admin/companies/' + company_id
        call('Reject company without CSRF', root + '/reject', 403, 'POST', {}, role='admin', bff=True, csrf=False)
        call('Reject synthetic company', root + '/reject', method='POST', data={}, role='admin', bff=True)
        reload = call('Reload rejected company', root, role='admin', bff=True)
        ensure(reload['verificationStatus'] == 'rejected', 'Company rejection did not persist')

    try:
        check('Admin authentication', setup_admin)
        if 'admin' not in jars or not jars['admin'].get('csrf'):
            raise Blocked('No valid admin session; remaining checks require login')
        if args.write_test:
            check('Cleanup recorded prior catalog intents', cleanup_catalog_intents)
        if args.followup:
            check('Repaired catalog industries CRUD persistence', lambda: catalog('industries'))
        if args.catalog_only:
            check('Catalog ' + args.catalog_only + ' CRUD persistence', lambda: catalog(args.catalog_only))
        if not args.orders_only and not args.followup and not args.catalog_only:
            check('Capabilities and missing APIs do not return mock data', integration_read)
            check('Company list/detail/documents', read_companies)
            check('Dashboard, timeseries and dated activity', dashboard)
            if not args.write_test:
                check('Orders list/filter/detail', read_orders)
            for type in ('positions', 'industries', 'skills'):
                check('Catalog ' + type + (' CRUD persistence' if args.write_test else ' read'), (lambda kind=type: catalog(kind)) if args.write_test else (lambda kind=type: call(kind + ' list', 'admin/catalog/' + kind, role='admin', bff=True)))
            check('Violation report list', lambda: call('Violation reports', 'admin/violation-reports', role='admin', bff=True))
        if args.write_test and not args.catalog_only:
            check('Candidate test identity', lambda: provision('candidate'))
            check('Recruiter test identity', lambda: provision('recruiter'))
            check('Unpaid test order detail and cancellation', order_fixture)
            check('Orders list/filter/detail', read_orders)
            if args.followup and fixtures.get('TEST_COMPANY_ID'):
                check('Repaired company rejection persists', reject_company)
            if not args.orders_only and not args.followup:
                check('Regular accounts denied in backend and BFF', regular_denied)
                check('Isolated company fixture', fixture_company)
            if fixtures.get('TEST_COMPANY_ID') and not args.orders_only and not args.followup:
                check('Report investigation/resolution/dismissal persists', reports)
                check('Document upload/read/verify/reject persists', documents)
                check('Company rejection persists', reject_company)
                check('Company approval', lambda: (_ for _ in ()).throw(Blocked('Synthetic company has DEMO tax code and no real legal documents. Tax lookup/approval is not fabricated.')))
    except Blocked as failure:
        results.append({'flow': 'Session prerequisite', 'status': 'BLOCKED', 'reason': str(failure)})
    finally:
        for type, item_id in list(reversed(created_rows)):
            check('Cleanup only test ' + type, lambda kind=type, target=item_id: call('Cleanup test catalog', f'admin/catalog/{kind}/{target}', 204, 'DELETE', role='admin', bff=True))
        for role in sessions:
            if jars[role].get('csrf'):
                check(role + ' BFF logout', lambda who=role: call(who + ' logout', 'auth/logout', 204, 'POST', {}, role=who, bff=True))
            check(role + ' gateway logout', lambda who=role: call(who + ' gateway logout', 'auth/logout', method='POST', data={'refreshToken': jars[who]['tokens']['refreshToken']}, role=who))
        report_path = ROOT / 'tmp' / ('admin-catalog-results.json' if args.catalog_only else 'admin-followup-results.json' if args.followup else 'admin-order-results.json' if args.orders_only else 'admin-flow-results.json')
        report_path.parent.mkdir(exist_ok=True)
        report_path.write_text(json.dumps(results, indent=2, ensure_ascii=False), encoding='utf-8')
        totals = {state: sum(row['status'] == state for row in results) for state in ('PASS', 'BLOCKED', 'FAIL')}
        print('Results: ' + json.dumps(totals), flush=True)
        print('Private fixture credentials are in .env.admin-test.local; report has no tokens or passwords.', flush=True)
    return 1 if any(row['status'] == 'FAIL' for row in results) else 0


if __name__ == '__main__':
    raise SystemExit(main())
