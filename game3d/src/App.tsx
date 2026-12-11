import { useMemo, useState } from 'react';
import World3D from './World3D';
import './styles.css';
import type { TruckItem, ContractItem, ActiveTrip } from './types';

const initialTrucks:TruckItem[]=[
 {id:'kamaz',name:'КамАЗ-54115',status:'IDLE',maxTons:24,speedKmh:82,fuelPer100km:34,engineCond:91,chassisCond:84,tiresCond:78},
 {id:'daf',name:'DAF XF 105',status:'IDLE',maxTons:26,speedKmh:90,fuelPer100km:28,engineCond:95,chassisCond:92,tiresCond:89},
 {id:'kenworth',name:'Kenworth W900',status:'IDLE',maxTons:38,speedKmh:96,fuelPer100km:38,engineCond:72,chassisCond:64,tiresCond:59}
];
const contracts:ContractItem[]=[
 {id:'kst-ast',origin:'Костанай',destination:'Астана',distanceKm:680,cargo:'Зерно / мука',tons:20,reward:14800,deadlineHours:14},
 {id:'kst-mow',origin:'Костанай',destination:'Москва',distanceKm:1980,cargo:'Металлопрокат',tons:24,reward:34500,deadlineHours:36},
 {id:'ber-rot',origin:'Берлин',destination:'Роттердам',distanceKm:660,cargo:'Электроника',tons:18,reward:19200,deadlineHours:12},
 {id:'sha-ala',origin:'Шанхай',destination:'Алматы',distanceKm:4650,cargo:'Контейнеры TIR',tons:32,reward:78000,deadlineHours:72}
];
export default function App(){
 const [trucks,setTrucks]=useState(initialTrucks); const [trips,setTrips]=useState<ActiveTrip[]>([]); const [balance,setBalance]=useState(250000); const [tab,setTab]=useState('world');
 const available=useMemo(()=>contracts.filter(c=>!trips.some(t=>t.contractId===c.id)),[trips]);
 function dispatch(c:ContractItem){const t=trucks.find(x=>x.status==='IDLE'&&x.maxTons>=c.tons&&Math.min(x.engineCond,x.chassisCond,x.tiresCond)>=15);if(!t)return;const fuel=Math.ceil(c.distanceKm/100*t.fuelPer100km*1.15);if(balance<fuel)return;setBalance(v=>v-fuel);setTrucks(v=>v.map(x=>x.id===t.id?{...x,status:'IN_TRANSIT'}:x));setTrips(v=>[...v,{id:'trip-'+c.id,truckId:t.id,contractId:c.id,progress:0,status:'ACTIVE'}]);}
 function tick(){setTrips(v=>v.map(t=>({...t,progress:Math.min(100,t.progress+8)})));setBalance(v=>v+0);}
 return <main className="shell"><header><div className="brand"><span className="brand-mark">FT</span><div><b>FREIGHT TYCOON</b><small>TRANSPORT COMPANY</small></div></div><div className="wallet"><small>КАПИТАЛ КОМПАНИИ</small><strong>{balance.toLocaleString('ru-RU')} ₸</strong></div></header>
 <nav>{[['world','Мир'],['contracts','Контракты'],['fleet','Автопарк']].map(([id,label])=><button className={tab===id?'selected':''} onClick={()=>setTab(id)} key={id}>{label}</button>)}</nav>
 {tab==='world'&&<><section className="hero"><div><small>ОПЕРАЦИОННЫЙ ЦЕНТР</small><h1>Ваша транспортная империя</h1><p>Управляйте парком, заключайте контракты и развивайте международную логистику.</p></div><div className="hero-stats"><b>{trucks.length}<small> тягача</small></b><b>{trips.length}<small> рейса</small></b></div></section><World3D trips={trips} trucks={trucks} contracts={contracts}/><div className="toolbar"><span>АКТИВНЫЕ ПЕРЕВОЗКИ</span><button onClick={tick}>Продвинуть время +8%</button></div>{trips.length?trips.map(t=><article className="trip" key={t.id}><b>{contracts.find(c=>c.id===t.contractId)?.origin} → {contracts.find(c=>c.id===t.contractId)?.destination}</b><span>{Math.round(t.progress)}%</span><div className="bar"><i style={{width:t.progress+'%'}}/></div></article>):<p className="empty">Нет активных рейсов. Откройте контракты, чтобы отправить первый груз.</p>}</>}
 {tab==='contracts'&&<><section className="section-head"><small>РЫНОК ГРУЗОПЕРЕВОЗОК</small><h1>Доступные контракты</h1></section><div className="cards">{available.map(c=><article className="contract" key={c.id}><small>{c.cargo} · {c.tons} т</small><h3>{c.origin} <span>→</span> {c.destination}</h3><p>{c.distanceKm.toLocaleString('ru-RU')} км · срок {c.deadlineHours} ч</p><div className="contract-foot"><b>{c.reward.toLocaleString('ru-RU')} ₸</b><button onClick={()=>dispatch(c)}>Назначить рейс</button></div></article>)}</div></>}
 {tab==='fleet'&&<><section className="section-head"><small>ТЕХНИКА И СОСТОЯНИЕ</small><h1>Автопарк</h1></section><div className="cards">{trucks.map(t=><article className="contract" key={t.id}><h3>{t.name}</h3><p>{t.maxTons} т · {t.speedKmh} км/ч · {t.fuelPer100km} л/100 км</p><div className="condition">Двигатель {t.engineCond}% · Шасси {t.chassisCond}% · Шины {t.tiresCond}%</div><small>{t.status==='IDLE'?'Свободен':'В рейсе'}</small></article>)}</div></>}
 <footer>FREIGHT TYCOON INC. · 3D MANAGEMENT SIMULATION</footer></main>;
}