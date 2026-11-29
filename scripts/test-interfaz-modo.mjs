import assert from 'node:assert/strict';
import vm from 'node:vm';
import {readFileSync} from 'node:fs';

const script=readFileSync(new URL('../src/main/resources/static/js/ubicacion-modo.js',import.meta.url),'utf8');
function ctxFor(role){
  const elements=new Map();const seen=[];let persisted=null;
  function element(key){if(!elements.has(key))elements.set(key,{hidden:false,innerHTML:'',textContent:'',classList:{toggle(){}},value:'',onclick:null,elements:{categoria:{value:''}}});return elements.get(key);}
  const ctx=vm.createContext({
    user:{id:'test-user'},appRole:role,mode:'trabajadores',userSkills:[],catalogs:{oficios:[]},
    $:element,document:{querySelectorAll(){return [];}},
    saveMode(x){persisted=x;},fillSelect(){},configureCategory(){},
    async view(x){seen.push(x);},async search(){},run(fn){return fn();},
    requireDB(){},notice(){},navigator:{},window:{},
    URL,URLSearchParams,AbortSignal,
  });
  vm.runInContext(script,ctx);
  return {ctx,seen,get persisted(){return persisted;},elements};
}

let c=ctxFor('CLIENTE');
await vm.runInContext('chooseMode("trabajar")',c.ctx);
assert.equal(vm.runInContext('mode',c.ctx),'trabajos');
assert.equal(c.persisted,'trabajar');
assert.equal(c.seen.at(-1),'explorar');
assert.match(c.elements.get('#publicarAccion').innerHTML,/Buscar ayudante/);
await vm.runInContext('chooseMode("contratar")',c.ctx);
assert.equal(vm.runInContext('mode',c.ctx),'trabajadores');
assert.equal(c.persisted,'contratar');

c=ctxFor('TRABAJADOR');
await vm.runInContext('chooseMode("contratar")',c.ctx);
assert.equal(vm.runInContext('mode',c.ctx),'trabajadores');
await vm.runInContext('chooseMode("trabajar")',c.ctx);
assert.equal(vm.runInContext('mode',c.ctx),'trabajos');

c=ctxFor('ADMIN');
await vm.runInContext('chooseMode("contratar")',c.ctx);
assert.equal(c.seen.at(-1),'admin');
assert.equal(c.persisted,null);
assert.equal(vm.runInContext('mode',c.ctx),'trabajadores');
console.log('Pruebas de cambio de modo: CLIENTE -> TRABAJADOR, TRABAJADOR -> CLIENTE y ADMIN aislado: OK');
