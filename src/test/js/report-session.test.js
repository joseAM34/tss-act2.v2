const test=require('node:test');
const assert=require('node:assert/strict');
const {createReportSession}=require('../../main/resources/static/js/report-session.js');
function fixture(){
  const f={events:[],token:null,calls:0,response:{status:200,ok:true,headers:{get:()=> 'application/json'},json:async()=>({owner:'original',csrfToken:'new-token',csrfHeader:'X-CSRF-TOKEN'})}};
  f.session=createReportSession({owner:'original',endpoint:'/admin/sesion-editor',report:s=>f.events.push(s),updateToken:t=>{f.token=t;},fetcher:async()=>{f.calls++;return f.response;}});return f;
}
test('sesión vencida se recupera explícitamente y renueva CSRF sin recargar',async()=>{
  const f=fixture();f.session.require();assert.equal(f.session.blocked(),true);assert.equal(f.calls,0);
  assert.equal(await f.session.reconnect(),true);assert.equal(f.token,'new-token');assert.equal(f.session.blocked(),false);assert.equal(f.events.at(-1),'restored');
});
test('otra cuenta no desbloquea el editor ni recibe su token',async()=>{
  const f=fixture();f.response.json=async()=>({owner:'different',csrfToken:'other',csrfHeader:'X-CSRF-TOKEN'});
  assert.equal(await f.session.reconnect(),false);assert.equal(f.token,null);assert.equal(f.session.blocked(),true);assert.equal(f.events.at(-1),'different');
});
test('redirección de login o 403 no se presentan como sesión recuperada',async()=>{
  const f=fixture();f.response.redirected=true;assert.equal(await f.session.reconnect(),false);assert.equal(f.events.at(-1),'required');
  f.response.redirected=false;f.response.status=403;assert.equal(await f.session.reconnect(),false);assert.equal(f.token,null);
});
test('servidor caído no se confunde con sesión vencida y no hay sondeo automático',async()=>{
  const f=fixture();f.response.ok=false;f.response.status=503;
  assert.equal(await f.session.reconnect(),false);assert.equal(f.events.at(-1),'unavailable');assert.equal(f.session.blocked(),false);assert.equal(f.session.unavailable(),true);assert.equal(f.calls,1);
});
test('un fallo de conexión pausa las operaciones de servidor hasta una reconexión válida',async()=>{
  const f=fixture();f.session.markUnavailable();
  assert.equal(f.session.unavailable(),true);assert.equal(f.session.blocked(),false);assert.equal(f.calls,0);
  assert.equal(await f.session.reconnect(),true);assert.equal(f.session.unavailable(),false);assert.equal(f.calls,1);
});
