import http from 'k6/http';
import {check,sleep} from 'k6';
// Isolated local pilot; read-only, no credentials or educational-record writes.
const BASE='http://127.0.0.1:8080/api/v1';
const vus=Number(__ENV.TARGET_VUS||'5');
if(!Number.isInteger(vus)||vus<1||vus>25)throw new Error('Local pilot: use 1-25 virtual users');
const routes=['/actuator/health','/schools','/districts'];
const thresholds={checks:['rate>0.98']};
for(const route of routes){
 thresholds['http_req_failed{name:'+route+'}']=['rate<0.02'];
 thresholds['http_req_duration{name:'+route+'}']=['p(95)<800'];
 thresholds['checks{name:'+route+'}']=['rate>0.98'];
}
export const options={scenarios:{local_pilot:{executor:'constant-vus',vus,duration:'30s'}},thresholds,maxRedirects:0};
export default function(){
 for(const route of routes){
  const r=http.get(BASE+route,{timeout:'5s',tags:{name:route}});
  check(r,{'valid response':v=>{try{const body=v.json();return v.status===200&&(route===routes[0]?body.status==='UP':Array.isArray(body));}catch(_){return false;}}},{name:route});
 }
 sleep(1);
}
