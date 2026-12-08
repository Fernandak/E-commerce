#!/usr/bin/env python3
"""Six real packaged services + disposable MySQL in a loopback-only network namespace."""
import base64
from decimal import Decimal
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid

ROOT = Path(sys.argv[1])
PORTS = {"eurekaserver":18761,"authserver":18081,"userapi":18082,
         "produtoapi":18083,"pedidoapi":18084,"cloudgateway":19090}
SERVICES = ("authserver","userapi","produtoapi","pedidoapi")
PROCESSES = {}
LOGS = {}
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))
USER_KEY = base64.b64encode(secrets.token_bytes(32)).decode()
STOCK_KEY = base64.b64encode(secrets.token_bytes(32)).decode()
PASSWORD = "fixture-" + secrets.token_hex(16)
TOKENS = []

def request(port, path, method="GET", body=None, token=None, key=None):
    headers = {"Accept":"application/json"}
    if body is not None:
        headers["Content-Type"]="application/json"
        body=json.dumps(body).encode()
    if token: headers["Authorization"]="Bearer "+token
    if key: headers["Idempotency-Key"]=key
    req=urllib.request.Request(f"http://127.0.0.1:{port}{path}",data=body,headers=headers,method=method)
    try:
        with OPENER.open(req,timeout=15) as res:
            return res.status,res.read()
    except urllib.error.HTTPError as err:
        return err.code,err.read()

def expect(label, actual, status):
    assert actual[0]==status, f"{label}: expected HTTP {status}, got {actual[0]}"
    print("PASS",label,actual[0],flush=True)
    return actual[1]

def gateway(path, method="GET", body=None, token=None, key=None):
    return request(PORTS["cloudgateway"],path,method,body,token,key)

def obj(raw):
    return json.loads(raw,parse_float=Decimal)

def ensure_running():
    for name,p in PROCESSES.items():
        if p.poll() is not None: raise RuntimeError(f"{name} exited with {p.returncode}")

def wait(label, check, seconds=90):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        ensure_running()
        try:
            if check():
                print("READY",label,flush=True)
                return
        except (OSError,urllib.error.URLError,ValueError):
            pass
        time.sleep(1)
    raise RuntimeError(f"Readiness timeout: {label}")

def listening(port):
    with socket.create_connection(("127.0.0.1",port),timeout=2):
        return True

def start(name):
    port=PORTS[name]
    env=dict(os.environ)
    env.update(ECOMMERCE_JWT_SECRET=USER_KEY,ECOMMERCE_ORDER_STOCK_SECRET=STOCK_KEY)
    args=[str(Path(env["JAVA_HOME"])/"bin/java"),"-Xms64m","-Xmx384m","-XX:ActiveProcessorCount=2",
          "-Djava.io.tmpdir="+str(ROOT/"jvm-tmp"),"-jar",str(ROOT/"jars"/(name+".jar")),
          "--spring.application.name="+name,"--server.address=127.0.0.1",f"--server.port={port}",
          "--eureka.client.service-url.defaultZone=http://127.0.0.1:18761/eureka/",
          "--eureka.instance.prefer-ip-address=true","--eureka.instance.ip-address=127.0.0.1",
          "--eureka.instance.hostname=localhost",f"--eureka.instance.non-secure-port={port}",
          "--eureka.client.registry-fetch-interval-seconds=1",
          "--eureka.client.initial-instance-info-replication-interval-seconds=1",
          "--eureka.instance.lease-renewal-interval-in-seconds=2",
          "--management.endpoints.web.exposure.exclude=*",
          "--spring.cloud.loadbalancer.retry.enabled=false"]
    if name=="eurekaserver":
        args += ["--eureka.client.register-with-eureka=false","--eureka.client.fetch-registry=false",
                 "--eureka.server.wait-time-in-ms-when-sync-empty=0","--eureka.server.enable-self-preservation=false",
                 "--eureka.server.response-cache-update-interval-ms=1000"]
    else:
        args += ["--eureka.client.register-with-eureka=true","--eureka.client.fetch-registry=true"]
    if name=="pedidoapi":
        args += ["--ecommerce.order-recovery.enabled=true", "--ecommerce.order-recovery.delay-ms=1000"]
    if name=="cloudgateway":
        args += ["--logging.level.org.springframework.cloud.gateway.route.RouteDefinitionRouteLocator=DEBUG"]
    if name in SERVICES:
        db="ec_accounts" if name in ("authserver","userapi") else "ec_fixture"
        env.update(ECOMMERCE_DB_URL=f"jdbc:mysql://127.0.0.1:33306/{db}?sslMode=DISABLED&allowPublicKeyRetrieval=true",
                   ECOMMERCE_DB_USERNAME="fixture",ECOMMERCE_DB_PASSWORD="fixture-only-not-a-secret")
        args += ["--spring.datasource.url="+env["ECOMMERCE_DB_URL"],"--spring.datasource.username=fixture",
                 "--spring.datasource.password=fixture-only-not-a-secret",
                 "--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
                 "--spring.jpa.hibernate.ddl-auto=validate","--spring.jpa.database-platform=org.hibernate.dialect.MySQLDialect",
                 "--spring.jpa.show-sql=false","--spring.jpa.properties.hibernate.show_sql=false",
                 "--spring.sql.init.mode=never","--spring.jpa.open-in-view=false"]
    log=(ROOT/(name+".log")).open("w")
    LOGS[name]=log
    PROCESSES[name]=subprocess.Popen(args,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    wait(name,lambda:listening(port))

def all_registered():
    code,raw=request(PORTS["eurekaserver"],"/eureka/apps")
    if code!=200: return False
    apps=obj(raw).get("applications",{}).get("application",[])
    if isinstance(apps,dict): apps=[apps]
    names={a.get("name","").lower() for a in apps if any(i.get("status")=="UP" for i in
        (a.get("instance",[]) if isinstance(a.get("instance",[]),list) else [a.get("instance",{})]))}
    return set(SERVICES)<=names

def sign_in(email,cpf):
    account={"nome":"Synthetic fixture","cpf":cpf,"email":email,"password":PASSWORD,"role":"admin","ativo":False}
    expect("register synthetic account",gateway("/user/register","POST",account),201)
    token=expect("authenticate via gateway",gateway("/auth/token","POST",{"username":email,"password":PASSWORD}),200).decode().strip()
    assert len(token.split("."))==3,"Expected compact JWT"
    TOKENS.append(token)
    part=token.split(".")[1]
    claims=obj(base64.urlsafe_b64decode(part+"="*((4-len(part)%4)%4)))
    identity=int(claims["sub"])
    assert identity>0 and claims["iss"]=="ecommerce-auth" and claims["aud"]=="ecommerce-api"
    account=obj(expect("read own account",gateway(f"/user/{identity}",token=token),200))
    assert account["idUsuario"]==identity and account["ativo"] and account["role"]=="user"
    assert "password" not in account
    return identity,token

def stock(token):
    product=obj(expect("read real catalog",gateway("/produto/id/100",token=token),200))
    assert product["idProduto"]==100 and product["valorUnitario"]==Decimal("12.50")
    return product["estoque"]

def run():
    start("eurekaserver")
    for name in SERVICES: start(name)
    wait("four registered backends",all_registered)
    start("cloudgateway")
    invalid_credentials={"username":"missing@example.invalid","password":"synthetic"}
    direct=request(PORTS["authserver"],"/auth/token","POST",invalid_credentials)[0]
    expect("direct invalid credentials", (direct, b""), 401)
    expect("direct external error route denied", request(PORTS["authserver"], "/error"), 403)
    last_status=None
    def route_ready():
        nonlocal last_status
        status=gateway("/auth/token","POST",invalid_credentials)[0]
        if status!=last_status:
            print("AUTH READINESS gateway HTTP",status,flush=True)
            last_status=status
        return status==401
    wait("gateway can route to authserver",route_ready)
    expect("gateway invalid credentials", gateway("/auth/token","POST",invalid_credentials), 401)
    expect("anonymous catalog denied",gateway("/produto/id/100"),401)
    owner,token=sign_in("owner@example.invalid","000.000.000-00")
    other,other_token=sign_in("other@example.invalid","111.111.111-11")
    assert owner!=other
    # The seeded stale reservation must be compensated by the scheduled worker, without customer action.
    wait("autonomous recovery completed", lambda: "order_recovery_batch completed=1 pending=0 skipped=0 errors=0" in (ROOT/"pedidoapi.log").read_text(errors="replace"), seconds=150)
    print("PASS autonomous recovery aggregate log",flush=True)
    expect("cross-account access denied",gateway(f"/user/{other}",token=token),403)
    expect("customer cannot reserve stock directly",gateway("/produto/reservarEstoque/100/1","POST",token=token,key=str(uuid.uuid4())),403)
    assert stock(token)==10
    key=str(uuid.uuid4())
    payload={"idUsuario":owner,"detalhesPedidoModel":[{"idProduto":100,"quantidade":3}]}
    expect("create order through gateway and Feign",gateway("/pedido/register","POST",payload,token,key),201)
    expect("identical replay",gateway("/pedido/register","POST",payload,token,key),201)
    assert stock(token)==7
    orders=obj(expect("read persisted order",gateway(f"/pedido/findall/{owner}",token=token),200))
    assert len(orders)==1 and orders[0]["totalPedido"]==Decimal("37.50")
    order_id=orders[0]["idPedido"]
    expect("cross-owner order lookup denied",gateway(f"/pedido/{order_id}",token=other_token),404)
    expect("reused key with different quantity denied",gateway("/pedido/register","POST",
        {"detalhesPedidoModel":[{"idProduto":100,"quantidade":2}]},token,key),409)
    assert stock(token)==7
    expect("insufficient stock compensated",gateway("/pedido/register","POST",
        {"detalhesPedidoModel":[{"idProduto":100,"quantidade":20}]},token,str(uuid.uuid4())),409)
    assert stock(token)==7
    expect("cancel order",gateway(f"/pedido/excluir/{order_id}","DELETE",token=token),200)
    expect("idempotent cancel replay",gateway(f"/pedido/excluir/{order_id}","DELETE",token=token),200)
    assert stock(token)==10
    print("FULL STACK HTTP VALIDATION PASSED",flush=True)

try:
    run()
except BaseException:
    for name in PROCESSES:
        text=(ROOT/(name+".log")).read_text(errors="replace")
        for secret in (USER_KEY,STOCK_KEY,PASSWORD,*TOKENS):
            text=text.replace(secret,"[REDACTED]")
        # Only startup and exception context; no HTTP bodies, credentials or entire logs.
        lines=text.splitlines()
        selected=set()
        for i,line in enumerate(lines):
            if any(marker in line for marker in ("APPLICATION FAILED","Caused by:"," ERROR ","Description:","Action:","Exception encountered during context initialization")):
                selected.update(range(max(0,i-1),min(len(lines),i+9)))
        for i,line in enumerate(lines):
            if "Started " in line or "RouteDefinitionRouteLocator" in line: selected.add(i)
        print("DIAGNOSTIC",name,"\n"+"\n".join(lines[i] for i in sorted(selected)[-70:]),flush=True)
    raise
finally:
    for process in reversed(list(PROCESSES.values())):
        if process.poll() is None: process.terminate()
    for process in PROCESSES.values():
        try: process.wait(timeout=15)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=5)
    for log in LOGS.values(): log.close()
