"""QA-only smoke: packaged Application + Job servers, real PostgreSQL, HTTP fixtures.

Requires the dedicated Docker container talent-application-qa-postgres and built
JARs for both services. Creates fresh databases; never drops/reuses databases.
Profile/Company and S3 are explicit local fixtures, not production services.
"""
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.request import Request, urlopen
from urllib.error import HTTPError
import base64
import hashlib
import hmac
import json
import os
import re
import subprocess
import threading
import time
import uuid

SERVICE = Path(__file__).resolve().parents[1]
ROOT = SERVICE.parents[1]
TARGET = SERVICE / "target"
CONTAINER = "talent-application-qa-postgres"
SECRET = "application-smoke-jwt-secret-32-characters!"
TOKEN = "application-smoke-grpc-service-token-32-characters"
USER, RECRUITER, COMPANY, JOB, RESUME = [str(uuid.uuid4()) for _ in range(5)]
PDF = b"%PDF-1.4 application smoke resume"
SOURCE = f"/source-resumes/{USER}/cv/resume.pdf"
objects = {SOURCE: PDF}

def sql(database, statement):
    result = subprocess.run(["docker", "exec", "-i", CONTAINER, "psql", "-U", "postgres", "-d", database,
                             "-v", "ON_ERROR_STOP=1", "-At"], input=statement, text=True, capture_output=True, check=True)
    return result.stdout.strip()

class Fixtures(BaseHTTPRequestHandler):
    def log_message(self, *args): pass
    def send(self, code, body=b"", content_type="application/json", head=False):
        self.send_response(code); self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body))); self.send_header("ETag", '"fixture-etag"'); self.end_headers()
        if not head: self.wfile.write(body)
    def do_HEAD(self):
        path = self.path.split("?",1)[0]
        if path == "/application-resumes" or path == "/application-resumes/": self.send(200,head=True)
        elif path in objects: self.send(200,objects[path],head=True)
        else: self.send(404,head=True)
    def do_GET(self):
        path = self.path.split("?",1)[0]
        if path == f"/api/v1/companies/{COMPANY}" or path == "/api/v1/recruiter/company":
            data = {"id": COMPANY, "name": "Smoke Company", "verificationStatus": "VERIFIED"}
        elif path == "/api/v1/candidate/profile":
            data = {"userId": USER, "fullName": "Smoke Candidate", "email": "smoke@example.com", "skills": ["Java"]}
        elif path == f"/api/v1/cvs/{RESUME}":
            data = {"id": RESUME, "userId": USER, "objectKey": SOURCE.removeprefix("/source-resumes/"),
                    "fileName": "resume.pdf", "contentType": "application/pdf", "sizeBytes": len(PDF), "version": 1}
        elif path in objects:
            self.send(200,objects[path],"application/pdf"); return
        else: self.send(404); return
        self.send(200,json.dumps({"success": True, "data": data}).encode())
    def do_PUT(self):
        from urllib.parse import unquote
        source = "/" + unquote(self.headers.get("x-amz-copy-source", "")).lstrip("/")
        if source not in objects: self.send(404); return
        objects[self.path] = bytes(objects[source])
        self.send(200,b'<CopyObjectResult><LastModified>2026-11-02T00:00:00Z</LastModified><ETag>"fixture-etag"</ETag></CopyObjectResult>',"application/xml")
    def do_DELETE(self):
        objects.pop(self.path,None); self.send(204)

def jwt(user, role, permissions):
    def enc(value): return base64.urlsafe_b64encode(json.dumps(value,separators=(",", ":")).encode()).decode().rstrip("=")
    unsigned = enc({"alg":"HS256","typ":"JWT"})+"."+enc({"sub":user,"roles":[role],"permissions":permissions,"exp":int(time.time())+600})
    signature = base64.urlsafe_b64encode(hmac.new(SECRET.encode(),unsigned.encode(),hashlib.sha256).digest()).decode().rstrip("=")
    return unsigned+"."+signature

def request(port, method, path, token=None, body=None, expected=200):
    headers = {"Content-Type":"application/json"}
    if token: headers["Authorization"]="Bearer "+token
    req=Request(f"http://127.0.0.1:{port}"+path, data=None if body is None else json.dumps(body).encode(),headers=headers,method=method)
    try:
        with urlopen(req,timeout=15) as response: code, data = response.status,response.read()
    except HTTPError as e: code,data = e.code,e.read()
    assert code==expected, f"{method} {path}: expected {expected}, got {code}, body={data.decode()}"
    return json.loads(data) if data else None

def start(jar, name, env):
    log_path=TARGET/f"smoke-{name}.log"
    handle=log_path.open("w",encoding="utf-8")
    java=Path(os.environ["JAVA_HOME"])/"bin/java.exe"
    process=subprocess.Popen([str(java),"-jar",str(jar)],env={**os.environ,**env},stdout=handle,stderr=subprocess.STDOUT,
                             creationflags=subprocess.CREATE_NO_WINDOW if os.name=="nt" else 0)
    return process,handle,log_path

def port_from_log(process, log):
    for _ in range(120):
        text=log.read_text(encoding="utf-8",errors="replace")
        match=re.search(r"Tomcat started on port (\d+)",text)
        if match: return int(match.group(1))
        if process.poll() is not None: raise RuntimeError(f"Server exited; inspect {log}")
        time.sleep(0.25)
    raise TimeoutError(f"Startup timed out; inspect {log}")

if __name__=="__main__":
    TARGET.mkdir(exist_ok=True)
    # Random suffix ensures reruns never truncate or overwrite an existing database.
    suffix=uuid.uuid4().hex[:8]
    app_db=f"application_qa_smoke_{suffix}"
    job_db=f"jobs_application_qa_{suffix}"
    sql("postgres",f"CREATE DATABASE {app_db}; CREATE DATABASE {job_db};")
    sql(app_db,"CREATE SCHEMA application;"); sql(job_db,"CREATE SCHEMA jobs;")
    fixtures=ThreadingHTTPServer(("127.0.0.1",0),Fixtures)
    threading.Thread(target=fixtures.serve_forever,daemon=True).start()
    fixture_url=f"http://127.0.0.1:{fixtures.server_port}"
    # Reserve a free gRPC port just before process startup.
    import socket
    with socket.socket() as sock: sock.bind(("127.0.0.1",0)); grpc_port=sock.getsockname()[1]
    processes=[]
    try:
        common={"DB_USERNAME":"postgres","DB_PASSWORD":"application-qa-only","MIGRATION_DB_USERNAME":"postgres",
                "MIGRATION_DB_PASSWORD":"application-qa-only","JWT_SECRET":SECRET,"JOBS_SCHEDULING_ENABLED":"false",
                "JOBS_GRPC_SERVICE_TOKEN":TOKEN,"COMPANY_SERVICE_URL":fixture_url}
        job_env={**common,"DB_URL":f"jdbc:postgresql://127.0.0.1:25433/{job_db}?currentSchema=jobs",
                 "JOBS_GRPC_ENABLED":"true","JOBS_GRPC_HOST":"127.0.0.1","JOBS_GRPC_PORT":str(grpc_port),
                 "JOBS_GRPC_ALLOW_PLAINTEXT":"true","JOBS_GRPC_TLS_CERTIFICATE":"","JOBS_GRPC_TLS_PRIVATE_KEY":""}
        # Job's HTTP port is configured as a Spring command-line override by environment property name.
        job_env["SERVER_PORT"]="0"
        job=start(ROOT/"services/job-posting-service/target/job-posting-service-0.0.1-SNAPSHOT.jar","job",job_env); processes.append(job)
        job_http=port_from_log(job[0],job[2])
        request(job_http,"GET","/health")
        sql(job_db,f"""INSERT INTO jobs.job_posts(job_post_id,company_id,created_by,title,location,job_type,experience_level,
            post_status,deadline,published_at) VALUES ('{JOB}','{COMPANY}','{RECRUITER}','Smoke Java Job','Da Nang','FULL_TIME','JUNIOR',
            'ACTIVE',now()+interval '1 day',now());
            INSERT INTO jobs.company_visibility(company_id,eligible,checked_at,valid_until)
            VALUES ('{COMPANY}',true,now(),now()+interval '10 minutes');""")
        app_env={**common,"DB_URL":f"jdbc:postgresql://127.0.0.1:25433/{app_db}?currentSchema=application",
                 "APP_SERVICE_PORT":"0","PROFILE_SERVICE_URL":fixture_url,"JOB_GRPC_HOST":"127.0.0.1",
                 "JOB_GRPC_PORT":str(grpc_port),"JOB_GRPC_ALLOW_PLAINTEXT":"true","JOB_GRPC_CA_CERTIFICATE":"",
                 "S3_ENDPOINT":fixture_url,"S3_PUBLIC_ENDPOINT":fixture_url,"S3_ACCESS_KEY":"fixture-access",
                 "S3_SECRET_KEY":"fixture-secret-key","S3_BUCKET_RESUMES":"source-resumes","S3_BUCKET_APPLICATIONS":"application-resumes"}
        app=start(SERVICE/"target/application-service-0.0.1-SNAPSHOT.jar","application",app_env); processes.append(app)
        app_http=port_from_log(app[0],app[2]); request(app_http,"GET","/health"); request(app_http,"GET","/ready")
        candidate=jwt(USER,"CANDIDATE",["application:create","application:read","application:delete"])
        recruiter=jwt(RECRUITER,"RECRUITER",["application:read","application:update"])
        body={"jobId":JOB,"resumeId":RESUME,"coverLetter":"Packaged integration smoke"}
        created=request(app_http,"POST","/api/v1/applications",candidate,body,201)["data"]
        path="/api/v1/applications/"+created["id"]
        assert created["jobSnapshot"]["title"]=="Smoke Java Job"
        listed=request(app_http,"GET",f"/api/v1/recruiter/jobs/{JOB}/applications",recruiter)["data"]
        assert listed["totalElements"]==1
        changed=request(app_http,"PATCH",path+"/status",recruiter,{"status":"reviewing","version":0})["data"]
        assert changed["version"]==1
        withdrawn=request(app_http,"POST",path+"/withdraw",candidate,{"version":1,"reason":"Smoke"})["data"]
        assert withdrawn["status"]=="withdrawn"
        objects.pop(SOURCE)
        download=request(app_http,"GET",path+"/resume",recruiter)["data"]
        with urlopen(download["url"],timeout=5) as response: assert response.read()==PDF
        assert request(app_http,"POST","/api/v1/applications",candidate,body,409)["error"]["code"]=="ALREADY_APPLIED"
        assert sql(app_db,"SELECT count(*) FROM application.outbox;")=="3"
        assert sql(app_db,"SELECT count(*) FROM application.status_history;")=="3"
        # Persist actual outbox samples for optional external schema validation.
        events=sql(app_db,"SELECT json_agg(payload)::text FROM application.outbox;")
        (TARGET/"smoke-events.json").write_text(events,encoding="utf-8")
        result={"result":"PASS","applicationDatabase":app_db,"jobDatabase":job_db,"outboxEvents":3,
                "checks":["packaged startup","migration from clean schemas","health/readiness","real Job gRPC status/snapshot",
                          "submit","recruiter list","review","withdraw","snapshot download after original deletion","duplicate 409"],
                "fixtures":["Company/Profile HTTP","S3 HTTP (not MinIO; does not validate SigV4)"]}
        (TARGET/"smoke-result.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
        print(json.dumps(result,indent=2))
    finally:
        for process,handle,_ in reversed(processes):
            process.terminate()
            try: process.wait(timeout=10)
            except subprocess.TimeoutExpired: process.kill(); process.wait()
            handle.close()
        fixtures.shutdown(); fixtures.server_close()
