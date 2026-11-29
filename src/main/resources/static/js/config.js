

const localFrontend = ['localhost','127.0.0.1'].includes(window.location.hostname)
  && window.location.port !== '8080';
window.CHAMBACERCA_CONFIG = {
  supabaseUrl: "https://fpknbpsaurtcdzkchhbx.supabase.co",
  supabaseKey: "sb_publishable_Uyg9HkLsy0gaYUOy4ELofg_Jof3sgiw",
  apiBaseUrl: localFrontend ? 'http://localhost:8080' : window.location.origin,
};
