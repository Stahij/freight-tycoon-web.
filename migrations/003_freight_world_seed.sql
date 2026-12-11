-- Freight Tycoon 3D playable logistics foundation.
INSERT INTO cities (code,name,country_code,population) VALUES
 ('KST','Костанай','KZ',250000),('AST','Астана','KZ',1400000),('MOW','Москва','RU',13000000),
 ('BER','Берлин','DE',3700000),('ROT','Роттердам','NL',650000),('SHA','Шанхай','CN',24000000),('ALA','Алматы','KZ',2200000)
ON CONFLICT (code) DO NOTHING;

INSERT INTO routes (origin_city_id,destination_city_id,distance_km,estimated_minutes)
SELECT a.id,b.id,v.distance, GREATEST(60,ROUND(v.distance::numeric/65*60)::int)
FROM (VALUES ('KST','AST',680),('KST','MOW',1980),('BER','ROT',660),('SHA','ALA',4650)) v(a,b,distance)
JOIN cities a ON a.code=v.a JOIN cities b ON b.code=v.b
ON CONFLICT (origin_city_id,destination_city_id) DO NOTHING;

INSERT INTO contracts (origin_city_id,destination_city_id,cargo_type,cargo_weight_kg,reward_minor,deadline_at,status)
SELECT a.id,b.id,v.cargo,v.tons*1000,v.reward*100,now()+(v.deadline::text || ' hours')::interval,'available'
FROM (VALUES
 ('KST','AST','Зерно / мука',20,14800,14),('KST','MOW','Металлопрокат',24,34500,36),
 ('BER','ROT','Электроника',18,19200,12),('SHA','ALA','Контейнеры TIR',32,78000,72)
) v(a,b,cargo,tons,reward,deadline)
JOIN cities a ON a.code=v.a JOIN cities b ON b.code=v.b
WHERE NOT EXISTS (SELECT 1 FROM contracts c WHERE c.origin_city_id=a.id AND c.destination_city_id=b.id AND c.status='available');

