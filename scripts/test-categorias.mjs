import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFileSync} from 'node:fs';
const file=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const trades=[
 {id:1,categoria_id:1,es_general:true,categoria:'Reparaciones',nombre:'General'},
 {id:2,categoria_id:1,es_general:false,categoria:'Reparaciones',nombre:'Electricista',especialidad:'Electricidad'},
 {id:3,categoria_id:1,es_general:false,categoria:'Reparaciones',nombre:'Electricidad',especialidad:'Electricidad'},
 {id:4,categoria_id:1,es_general:false,categoria:'Reparaciones',nombre:'Gasfitería'},
 {id:5,categoria_id:2,es_general:true,categoria:'Limpieza',nombre:'General'},
 {id:6,categoria_id:2,es_general:false,categoria:'Limpieza',nombre:'Jardinería'},
];
const ctx=vm.createContext({catalogs:{oficios:trades}});
vm.runInContext(file('src/main/resources/static/js/categorias.js'),ctx);
const evaluate=expr=>JSON.parse(JSON.stringify(vm.runInContext(expr,ctx)));
assert.equal(evaluate('categoriesOf(catalogs.oficios).length'),2);
assert.equal(evaluate('matchTrade(2,1,3)'),true,'alias histórico equivale a subcategoría');
assert.equal(evaluate('matchTrade(2,2,3)'),false);
assert.equal(evaluate('matchTrade(4,1,3)'),false);
assert.deepEqual(evaluate('relevantTradeIds([2])'),[1,2,3]);
assert.deepEqual(evaluate('relevantTradeIds([1])'),[1,2,3,4]);
assert.deepEqual(evaluate('relevantTradeIds([6])'),[5,6]);
assert.deepEqual(evaluate('relevantTradeIds([])'),[]);
const sql=file('sql/2026-11-28-categorias.sql');
assert.match(sql,/DO \$cc_migration\$/);assert.match(sql,/\$cc_migration\$ LANGUAGE plpgsql;/);assert.match(sql,/CREATE UNIQUE INDEX IF NOT EXISTS cc_oficio_general_por_categoria/);
assert.doesNotMatch(sql,/DROP TABLE (?:IF EXISTS )?public\.|DELETE FROM public\./i);
const html=file('src/main/resources/static/index.html');assert.match(html,/id="jobPreviewDialog"/);assert.match(html,/data-bs-dismiss="modal"/);
const jobs=file('src/main/resources/static/js/trabajos.js');assert.match(jobs,/data-job-preview/);assert.match(jobs,/esc\(p\.descripcion/);
for(const view of ['explorar','publicar','perfil'])assert.match(file(`src/main/resources/static/vistas/${view}.html`),/name="categoria"/);
console.log('OK: jerarquía, equivalencias históricas, coincidencia general/especializada y estructura de tarjetas y migración (sin ejecutar SQL).');
