const TRUCKS=[
 {model:'КамАЗ-54115',capacity:24000,condition:84},
 {model:'DAF XF 105',capacity:26000,condition:92},
 {model:'Kenworth W900',capacity:38000,condition:65}
];
const DRIVERS=[
 {name:'А. Громов',skill:84,salary:14000},
 {name:'М. Вебер',skill:79,salary:16500},
 {name:'В. Савельев',skill:91,salary:17500}
];
export function createFleetService({pool}){
 return {
  async ensureStarter(companyId){
   const client=await pool.connect();
   try{
    await client.query('BEGIN');
    await client.query('SELECT pg_advisory_xact_lock(hashtextextended($1, 0))',[companyId]);
    const branch=await client.query('SELECT id FROM branches WHERE company_id=$1 ORDER BY opened_at LIMIT 1',[companyId]);
    let branchId=branch.rows[0]?.id;
    if(!branchId){
     const city=await client.query("SELECT id FROM cities WHERE code='KST'");
     if(!city.rowCount) throw new Error('Game world is not seeded; run database migrations.');
     const made=await client.query("INSERT INTO branches(company_id,city_id,name) VALUES($1,$2,'Главная база') RETURNING id",[companyId,city.rows[0].id]);
     branchId=made.rows[0].id;
    }
    const count=await client.query('SELECT count(*)::int AS n FROM vehicles WHERE company_id=$1',[companyId]);
    if(!count.rows[0].n){
     for(const t of TRUCKS) await client.query("INSERT INTO vehicles(company_id,branch_id,model,capacity_kg,condition,status) VALUES($1,$2,$3,$4,$5,'available')",[companyId,branchId,t.model,t.capacity,t.condition]);
    }
    const drivers=await client.query("SELECT count(*)::int AS n FROM employees WHERE company_id=$1 AND role='driver'",[companyId]);
    if(!drivers.rows[0].n){
     for(const d of DRIVERS) await client.query("INSERT INTO employees(company_id,branch_id,full_name,role,skill,salary_minor,status) VALUES($1,$2,$3,'driver',$4,$5,'available')",[companyId,branchId,d.name,d.skill,d.salary*100]);
    }
    const cash=await client.query('SELECT count(*)::int AS n FROM ledger_entries WHERE company_id=$1',[companyId]);
    if(!cash.rows[0].n) await client.query("INSERT INTO ledger_entries(company_id,amount_minor,entry_type,idempotency_key,metadata) VALUES($1,25000000,'starter_capital','starter-capital-v1','{}')",[companyId]);
    await client.query('COMMIT');
   }catch(e){await client.query('ROLLBACK');throw e;}finally{client.release();}
  },
  async getState(companyId){
   await this.ensureStarter(companyId);
   await this.advanceWorld(companyId);
   const [company,vehicles,drivers,contracts,trips,balance]=await Promise.all([
    pool.query('SELECT id,name,reputation FROM companies WHERE id=$1',[companyId]),
    pool.query("SELECT id,model AS name,capacity_kg AS capacity,condition,status FROM vehicles WHERE company_id=$1 ORDER BY created_at",[companyId]),
    pool.query("SELECT id,full_name AS name,skill,fatigue,status FROM employees WHERE company_id=$1 AND role='driver' ORDER BY created_at",[companyId]),
    pool.query("SELECT c.id,c.cargo_type AS cargo,c.cargo_weight_kg AS weight,c.reward_minor AS reward,c.deadline_at AS deadline,a.name AS origin,b.name AS destination,r.distance_km AS distance FROM contracts c JOIN cities a ON a.id=c.origin_city_id JOIN cities b ON b.id=c.destination_city_id JOIN routes r ON r.origin_city_id=a.id AND r.destination_city_id=b.id WHERE c.status='available' OR (c.accepted_by_company_id=$1 AND c.status IN ('accepted','in_transit')) ORDER BY c.deadline_at LIMIT 30",[companyId]),
    pool.query("SELECT t.id,t.contract_id,t.status,t.distance_total_km AS distance,t.distance_remaining_km AS remaining,t.started_at,t.eta_at,v.model AS truck_name,e.full_name AS driver_name,c.cargo_type AS cargo,a.name AS origin,b.name AS destination FROM trips t JOIN vehicles v ON v.id=t.vehicle_id JOIN employees e ON e.id=t.driver_id JOIN contracts c ON c.id=t.contract_id JOIN cities a ON a.id=c.origin_city_id JOIN cities b ON b.id=c.destination_city_id WHERE t.company_id=$1 AND t.status='in_transit' ORDER BY t.started_at",[companyId]),
    pool.query('SELECT COALESCE(sum(amount_minor),0)::bigint AS amount FROM ledger_entries WHERE company_id=$1',[companyId])
   ]);
   return {company:company.rows[0],vehicles:vehicles.rows,drivers:drivers.rows,contracts:contracts.rows,trips:trips.rows,balance:Number(balance.rows[0].amount)/100};
  },
  async advanceWorld(companyId){
   const client=await pool.connect();
   try{
    await client.query('BEGIN');
    const active=await client.query("SELECT t.id,t.contract_id,t.vehicle_id,t.driver_id,t.distance_total_km,t.distance_remaining_km,t.started_at,t.eta_at,c.reward_minor,GREATEST(1,EXTRACT(EPOCH FROM (t.eta_at-t.started_at))) AS duration_seconds,GREATEST(0,EXTRACT(EPOCH FROM (now()-t.started_at))) AS elapsed_seconds FROM trips t JOIN contracts c ON c.id=t.contract_id WHERE t.company_id=$1 AND t.status='in_transit' FOR UPDATE OF t",[companyId]);
    for(const t of active.rows){
     const ratio=Math.min(1,Number(t.elapsed_seconds)/Number(t.duration_seconds));
     const remaining=Math.max(0,Number(t.distance_total_km)*(1-ratio));
     await client.query('UPDATE trips SET distance_remaining_km=$2 WHERE id=$1',[t.id,remaining]);
     if(ratio>=1){
      await client.query("UPDATE trips SET status='completed',distance_remaining_km=0,completed_at=now() WHERE id=$1",[t.id]);
      await client.query("UPDATE contracts SET status='completed',completed_at=now() WHERE id=$1",[t.contract_id]);
      await client.query("UPDATE vehicles SET status='available',condition=GREATEST(15,condition-2.5) WHERE id=$1",[t.vehicle_id]);
      await client.query("UPDATE employees SET status='available',fatigue=GREATEST(0,fatigue-10) WHERE id=$1",[t.driver_id]);
      await client.query("INSERT INTO ledger_entries(company_id,amount_minor,entry_type,reference_type,reference_id,idempotency_key) VALUES($1,$2,'contract_reward','trip',$3,$4) ON CONFLICT(company_id,idempotency_key) DO NOTHING",[companyId,t.reward_minor,t.id,'reward-'+t.id]);
     }
    }
    await client.query('COMMIT');
   }catch(e){await client.query('ROLLBACK');throw e;}finally{client.release();}
  },
  async dispatch(companyId,contractId,vehicleId,driverId){
   const client=await pool.connect();
   try{
    await client.query('BEGIN');
    // Serialize a company's dispatches so concurrent fuel checks cannot overspend its ledger balance.
    const company=(await client.query('SELECT id FROM companies WHERE id=$1 FOR UPDATE',[companyId])).rows[0];
    if(!company) throw Object.assign(new Error('Компания не найдена.'),{code:'COMPANY_NOT_FOUND'});
    const contract=(await client.query("SELECT c.*,r.distance_km,r.estimated_minutes FROM contracts c JOIN routes r ON r.origin_city_id=c.origin_city_id AND r.destination_city_id=c.destination_city_id WHERE c.id=$1 AND c.status='available' AND c.deadline_at>now() AND r.active=true FOR UPDATE OF c",[contractId])).rows[0];
    const vehicle=(await client.query("SELECT * FROM vehicles WHERE id=$1 AND company_id=$2 FOR UPDATE",[vehicleId,companyId])).rows[0];
    const driver=(await client.query("SELECT * FROM employees WHERE id=$1 AND company_id=$2 AND role='driver' FOR UPDATE",[driverId,companyId])).rows[0];
    if(!contract||!vehicle||!driver) throw Object.assign(new Error('Рейс или ресурс уже недоступен.'),{code:'RESOURCE_UNAVAILABLE'});
    if(vehicle.status!=='available'||driver.status!=='available'||vehicle.capacity_kg<contract.cargo_weight_kg||Number(vehicle.condition)<15) throw Object.assign(new Error('Тягач или водитель не подходит для контракта.'),{code:'RESOURCE_NOT_READY'});
    const fuel=Math.ceil(contract.distance_km/100*32*1.15*100);
    const cash=Number((await client.query('SELECT COALESCE(sum(amount_minor),0)::bigint AS n FROM ledger_entries WHERE company_id=$1',[companyId])).rows[0].n);
    if(cash<fuel) throw Object.assign(new Error('Недостаточно средств на топливо.'),{code:'INSUFFICIENT_FUNDS'});
    const trip=(await client.query("INSERT INTO trips(contract_id,company_id,vehicle_id,driver_id,distance_total_km,distance_remaining_km,eta_at) VALUES($1,$2,$3,$4,$5,$5,now()+($6||' minutes')::interval) RETURNING id,eta_at",[contractId,companyId,vehicleId,driverId,contract.distance_km,contract.estimated_minutes])).rows[0];
    await client.query("UPDATE contracts SET status='in_transit',accepted_by_company_id=$2,accepted_at=now() WHERE id=$1",[contractId,companyId]);
    await client.query("UPDATE vehicles SET status='in_trip' WHERE id=$1",[vehicleId]);
    await client.query("UPDATE employees SET status='working' WHERE id=$1",[driverId]);
    await client.query("INSERT INTO ledger_entries(company_id,amount_minor,entry_type,reference_type,reference_id,idempotency_key) VALUES($1,$2,'fuel_expense','trip',$3,$4)",[companyId,-fuel,trip.id,'fuel-'+trip.id]);
    await client.query('COMMIT');return trip;
   }catch(e){await client.query('ROLLBACK');throw e;}finally{client.release();}
  }
 };
}
