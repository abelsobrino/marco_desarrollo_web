import assert from 'node:assert/strict';
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { resolve, join } from 'node:path';
import vm from 'node:vm';

const root = resolve(import.meta.dirname, '..');
const resource = join(root, 'src/main/resources/static');
const read = path => readFileSync(join(root, path), 'utf8');

const config = read('src/main/resources/static/js/config.js');
for(const [location, expected] of [
  [{hostname:'localhost',port:'5500',origin:'http://localhost:5500'},'http://localhost:8080'],
  [{hostname:'localhost',port:'8080',origin:'http://localhost:8080'},'http://localhost:8080'],
  [{hostname:'chamba-cerca.netlify.app',port:'',origin:'https://chamba-cerca.netlify.app'},'https://chamba-cerca.netlify.app']
]) {
  const context = {window:{location}};
  vm.runInNewContext(config, context);
  assert.equal(context.window.CHAMBACERCA_CONFIG.apiBaseUrl, expected);
}
const views = read('src/main/resources/static/js/cargar-vistas.js');
assert.match(views, /"admin-otp"/);
const otpHTML=read('src/main/resources/static/vistas/admin-otp.html');
for(const id of ['adminOtp','validarAdminOtp','adminOtpEmail','adminOtpCodigo','adminOtpCancelar'])
  assert.ok(otpHTML.includes(`id="${id}"`),`Falta el elemento ${id}`);
// Informes: controles, rutas protegidas, motor de PDF local (sin CDNs).
const reportsHTML=read('src/main/resources/static/vistas/admin.html');
const reportJS=read('src/main/resources/static/js/admin-reportes.js');
const reportAPI=read('src/main/java/pe/edu/utp/chambacerca/AdminReportsController.java');
const reportService=read('src/main/java/pe/edu/utp/chambacerca/AdminReportService.java');
const reportPDF=read('src/main/java/pe/edu/utp/chambacerca/AdminPdfWriter.java');
for(const id of ['adminReportes','adminReportPdf','adminReportExcel','adminReportForm','adminReportSecciones','adminReportColumnas','adminReportTablas','adminReportKpis'])
  assert.ok(reportsHTML.includes(`id="${id}"`), `Falta ${id}`);
assert.match(views, /"js\/admin-reportes\.js"/);
assert.match(reportAPI, /\/pdf/);
assert.match(reportAPI, /\/xlsx/);
assert.doesNotMatch(reportAPI, /\/csv/);
assert.match(reportService, /EXPORT_ROWS_PER_SECTION/);
assert.match(reportPDF, /%PDF-1\.4/);
assert.match(reportJS, /adminReportDownload/);
const auth = read('src/main/java/pe/edu/utp/chambacerca/AuthController.java');
const security=read('src/main/java/pe/edu/utp/chambacerca/SecurityConfig.java');
assert.match(auth, /requires_admin_otp/);
assert.match(auth, /\/api\/auth\/admin\/verify/);
assert.match(security, /admin_verified_sessions/);
if(existsSync(join(root,'sql/2026-11-12-admin-login-otp.sql')))assert.match(read('sql/2026-11-12-admin-login-otp.sql'),/CREATE TABLE IF NOT EXISTS public.admin_verified_sessions/);
else console.warn('OMITIDO: SQL histórico de OTP no incluido en ZIP original. Verificar en Supabase.');
for(const entry of readdirSync(join(resource,'js')).filter(x=>x.endsWith('.js'))) {
  const script = readFileSync(join(resource,'js',entry),'utf8');
  // Todas las páginas y scripts existen y pueden analizarse como JS por separado.
  new vm.Script(script,{filename:entry});
}
console.log('Comprobaciones estáticas correctas: API local/Netlify, pantalla OTP y archivos de seguridad.');
console.log('PENDIENTE: integración real con Supabase, PostgreSQL y Maven en tu equipo.');
