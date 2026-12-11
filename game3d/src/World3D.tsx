import { useEffect, useRef } from 'react';
import * as THREE from 'three';
import type { ActiveTrip, ContractItem, TruckItem } from './types';

export default function World3D({trips,trucks,contracts}:{trips:ActiveTrip[];trucks:TruckItem[];contracts:ContractItem[]}) {
 const host=useRef<HTMLDivElement>(null);
 const meshes=useRef<THREE.Group[]>([]);
 const live=useRef({trips,trucks,contracts});
 useEffect(()=>{live.current={trips,trucks,contracts};},[trips,trucks,contracts]);
 useEffect(()=>{
  const el=host.current;if(!el)return;
  const scene=new THREE.Scene();scene.background=new THREE.Color('#101a1b');scene.fog=new THREE.Fog('#101a1b',18,58);
  const camera=new THREE.PerspectiveCamera(42,1,.1,120);camera.position.set(0,16,25);camera.lookAt(0,0,0);
  const renderer=new THREE.WebGLRenderer({antialias:true});renderer.setPixelRatio(Math.min(devicePixelRatio||1,1.5));renderer.shadowMap.enabled=true;el.appendChild(renderer.domElement);
  scene.add(new THREE.HemisphereLight('#dce8d5','#27312b',2));
  const sun=new THREE.DirectionalLight('#ffd69a',2.4);sun.position.set(-8,15,7);sun.castShadow=true;scene.add(sun);
  const ground=new THREE.Mesh(new THREE.PlaneGeometry(70,70),new THREE.MeshStandardMaterial({color:'#26352c'}));ground.rotation.x=-Math.PI/2;ground.position.y=-.18;ground.receiveShadow=true;scene.add(ground);
  const road=new THREE.Mesh(new THREE.PlaneGeometry(54,7),new THREE.MeshStandardMaterial({color:'#30383a'}));road.rotation.x=-Math.PI/2;road.position.y=-.1;scene.add(road);
  for(let x=-24;x<=24;x+=5){const m=new THREE.Mesh(new THREE.BoxGeometry(2.5,.025,.12),new THREE.MeshBasicMaterial({color:'#d5b76e'}));m.position.set(x,-.04,0);scene.add(m);}
  const building=(x:number,z:number,w:number,h:number,d:number,c:string)=>{const m=new THREE.Mesh(new THREE.BoxGeometry(w,h,d),new THREE.MeshStandardMaterial({color:c}));m.position.set(x,h/2-.16,z);m.castShadow=true;scene.add(m);};
  building(-17,-10,7,3.5,5,'#58665c');building(-8,-12,5,5,6,'#4b5c54');building(15,-11,8,4,6,'#59665a');building(19,10,6,6,7,'#4b5b54');
  const makeTruck=(color:string)=>{const g=new THREE.Group();const mat=new THREE.MeshStandardMaterial({color,metalness:.12,roughness:.62});const trailer=new THREE.Mesh(new THREE.BoxGeometry(3.6,1.25,1.55),mat);trailer.position.set(-.45,1.05,0);trailer.castShadow=true;g.add(trailer);const cab=new THREE.Mesh(new THREE.BoxGeometry(1.15,1.4,1.48),new THREE.MeshStandardMaterial({color:'#c6c8bc'}));cab.position.set(1.9,1.12,0);g.add(cab);for(const x of [-1.55,-.25,1.85])for(const z of [-.82,.82]){const w=new THREE.Mesh(new THREE.CylinderGeometry(.36,.36,.22,12),new THREE.MeshStandardMaterial({color:'#111516'}));w.rotation.x=Math.PI/2;w.position.set(x,.42,z);g.add(w);}return g;};
  meshes.current=[makeTruck('#b47732'),makeTruck('#587c8a'),makeTruck('#7b8a58')];meshes.current.forEach((g,i)=>{g.position.set(-12+i*11,0,i===1?-2:2.4);scene.add(g);});
  const resize=()=>{const w=Math.max(1,el.clientWidth),h=Math.max(1,el.clientHeight);camera.aspect=w/h;camera.updateProjectionMatrix();renderer.setSize(w,h,false);};const obs=new ResizeObserver(resize);obs.observe(el);resize();
  let selectedCity='Костанай';let frame=0;const draw=()=>{frame=requestAnimationFrame(draw);const state=live.current;const now=Date.now();state.trucks.forEach((truck,i)=>{const g=meshes.current[i];if(!g)return;const trip=state.trips.find(t=>t.truckId===truck.id);if(!trip||!(trip.origin===selectedCity||trip.destination===selectedCity)){g.visible=false;return;}const startTime=trip.startedAt?Date.parse(trip.startedAt):NaN,endTime=trip.etaAt?Date.parse(trip.etaAt):NaN;const timed=Number.isFinite(startTime)&&Number.isFinite(endTime)&&endTime>startTime;const progress=timed?THREE.MathUtils.clamp((now-startTime)/(endTime-startTime),0,1):THREE.MathUtils.clamp(trip.progress/100,0,1);g.visible=true;g.position.set(-23+46*progress,.0,(i-1)*2.4);g.rotation.y=0;});renderer.render(scene,camera);};draw();
  return()=>{cancelAnimationFrame(frame);obs.disconnect();renderer.dispose();scene.traverse(o=>{if(o instanceof THREE.Mesh){o.geometry.dispose();const m=o.material;Array.isArray(m)?m.forEach(x=>x.dispose()):m.dispose();}});el.removeChild(renderer.domElement);meshes.current=[];};
 },[]);
 return <div className="world3d" ref={host}><div className="world3d-caption"><b>ТРАНСПОРТНЫЙ УЗЕЛ</b><span>3D WORLD · LIVE DISPATCH</span></div><div className="world3d-legend">● База　● Тягачи и рейсы</div><div className="city-view"><label htmlFor="city-view-select">ГОРОД НАБЛЮДЕНИЯ</label><select id="city-view-select" defaultValue="Костанай" onChange={e=>{const city=e.target.value;const state=live.current;const now=Date.now();state.trucks.forEach((truck,i)=>{const g=meshes.current[i];if(!g)return;const trip=state.trips.find(t=>t.truckId===truck.id);if(!trip||!(trip.origin===city||trip.destination===city)){g.visible=false;return;}const a=trip.startedAt?Date.parse(trip.startedAt):NaN,b=trip.etaAt?Date.parse(trip.etaAt):NaN;const p=Number.isFinite(a)&&Number.isFinite(b)&&b>a?THREE.MathUtils.clamp((now-a)/(b-a),0,1):THREE.MathUtils.clamp(trip.progress/100,0,1);g.visible=true;g.position.set(-23+46*p,.0,(i-1)*2.4);});}}>{Array.from(new Set(contracts.flatMap(c=>[c.origin,c.destination]))).map(city=><option key={city} value={city}>{city}</option>)}</select></div></div>;
}