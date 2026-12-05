// Prueba de punta a punta del servidor de la página pública (SSR, ADR-0009 paso 5D-2).
//
// Levanta el servidor Node ya compilado (dist/frontend/server/server.mjs) contra un backend de mentira y le hace
// pedidos con distintos dominios, como haría un navegador o el robot de WhatsApp. Se corre después de `ng build`:
//   npm run build && npm run test:ssr
//
// Usa node:http para los pedidos (y no fetch) porque hay que mandar el header Host, que fetch ignora.

import { spawn } from 'node:child_process';
import { createServer, request } from 'node:http';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';

const SERVIDOR = fileURLToPath(new URL('../dist/frontend/server/server.mjs', import.meta.url));

const PAGINA = {
  gimnasio: 'Gym Norte',
  tema: { logo: 'logo-1', colorPrincipal: '#112233', colorSecundario: '#F59E0B' },
  publicada: true,
  bloques: [
    {
      tipo: 'PORTADA',
      visible: true,
      // Un texto con etiquetas: tiene que llegar como texto, nunca como HTML.
      titulo: 'Entrená <script>alert(1)</script> fuerte',
      frase: 'Musculación y funcional en el centro "de verdad"',
      textoBoton: 'Inscribite',
      fotos: ['foto-1', 'foto-2'],
    },
    {
      tipo: 'HORARIOS',
      visible: true,
      titulo: 'Horarios',
      filas: [{ dias: 'Lun a vie', horario: '7 a 23' }],
    },
  ],
};

// ---------- backend de mentira: responde según el Host, como el de verdad ----------
const pedidosAlBackend = [];
const backend = createServer((req, res) => {
  pedidosAlBackend.push({ ruta: req.url, host: req.headers.host, cookie: req.headers.cookie });
  const esGymNorte = (req.headers.host ?? '').split(':')[0] === 'gym-norte.localhost';
  const json = (estado, cuerpo) => {
    res.writeHead(estado, { 'content-type': 'application/json' });
    res.end(JSON.stringify(cuerpo));
  };
  if (!esGymNorte) return json(404, { error: 'no encontrado' });
  if (req.url === '/api/gimnasio')
    return json(200, {
      slug: 'gym-norte',
      nombre: 'Gym Norte',
      zonaHoraria: 'America/Buenos_Aires',
    });
  if (req.url === '/api/gimnasio/bienvenida')
    return json(200, { mensaje: 'Bienvenido a Gym Norte' });
  if (req.url === '/api/pagina') return json(200, PAGINA);
  return json(404, {});
});

function escuchar(servidor) {
  return new Promise((ok) => servidor.listen(0, '127.0.0.1', () => ok(servidor.address().port)));
}

function pedir(puerto, ruta, host, headers = {}) {
  return new Promise((ok, mal) => {
    const req = request(
      { host: '127.0.0.1', port: puerto, path: ruta, headers: { host, ...headers } },
      (res) => {
        let cuerpo = '';
        res.setEncoding('utf8');
        res.on('data', (c) => (cuerpo += c));
        res.on('end', () => ok({ estado: res.statusCode, html: cuerpo, headers: res.headers }));
      },
    );
    req.on('error', mal);
    req.end();
  });
}

async function puertoLibre() {
  const s = createServer();
  const p = await escuchar(s);
  await new Promise((ok) => s.close(ok));
  return p;
}

// ---------- arrancar el servidor SSR ----------
const puertoBackend = await escuchar(backend);
const puerto = await puertoLibre();
const ssr = spawn(process.execPath, [SERVIDOR], {
  env: {
    ...process.env,
    PORT: String(puerto),
    GYM_API_INTERNA: `http://127.0.0.1:${puertoBackend}`,
  },
  stdio: ['ignore', 'pipe', 'pipe'],
});
let salida = '';
ssr.stdout.on('data', (d) => (salida += d));
ssr.stderr.on('data', (d) => (salida += d));
await new Promise((ok, mal) => {
  const limite = setTimeout(() => mal(new Error('El servidor SSR no arrancó:\n' + salida)), 15000);
  ssr.stdout.on('data', () => {
    if (salida.includes('escuchando')) {
      clearTimeout(limite);
      ok();
    }
  });
  ssr.on('exit', (c) => mal(new Error(`El servidor SSR terminó (${c}):\n${salida}`)));
});

const casos = [];
const caso = (nombre, fn) => casos.push({ nombre, fn });
const HOST = `gym-norte.localhost:${puerto}`;

caso('"/" llega armada: contenido, título y etiquetas para compartir', async () => {
  const { estado, html } = await pedir(puerto, '/', HOST);
  assert.equal(estado, 200);
  assert.match(html, /<html lang="es"/);
  assert.match(html, /Musculación y funcional/); // el texto de la portada está en el HTML
  assert.match(html, /Lun a vie/); // y el de los otros bloques
  assert.match(
    html,
    /<title>Gym Norte · Entrená &lt;script&gt;alert\(1\)&lt;\/script&gt; fuerte<\/title>/,
  );
  assert.match(
    html,
    new RegExp(`<meta property="og:image" content="http://${HOST}/api/media/foto-1/1600">`),
  );
  assert.match(html, new RegExp(`<meta property="og:url" content="http://${HOST}/">`));
  assert.match(
    html,
    /<meta property="og:description" content="Musculación y funcional en el centro &quot;de verdad&quot;">/,
  );
  assert.match(html, /<meta name="twitter:card" content="summary_large_image">/);
  // Angular marca el HTML para hidratarlo y le deja los datos al navegador (TransferState).
  assert.match(html, /ngh=/);
  assert.match(html, /<script id="ng-state" type="application\/json">/);
});

caso(
  'un texto con etiquetas nunca llega como HTML (ni en la página ni en los datos para el navegador)',
  async () => {
    const { html } = await pedir(puerto, '/', HOST);
    assert.ok(
      !html.includes('<script>alert(1)</script>'),
      'apareció un <script> del texto del diseñador',
    );
  },
);

caso('al backend le llega el dominio del visitante y nunca sus cookies', async () => {
  pedidosAlBackend.length = 0;
  await pedir(puerto, '/', HOST, { cookie: 'SESSION=secreta; __Host-XSRF-TOKEN=x' });
  assert.deepEqual(pedidosAlBackend.map((p) => p.ruta).sort(), [
    '/api/gimnasio',
    '/api/gimnasio/bienvenida',
    '/api/pagina',
  ]);
  for (const p of pedidosAlBackend) {
    assert.equal(p.host, HOST);
    assert.equal(p.cookie, undefined);
  }
});

caso(
  'el HTML armado no depende de quién lo pide (sin datos personales: se puede guardar en caché)',
  async () => {
    const sinCookie = await pedir(puerto, '/', HOST);
    const conCookie = await pedir(puerto, '/', HOST, { cookie: 'SESSION=otra' });
    const limpio = (h) =>
      h.replace(/ng-state" type="application\/json">[^<]*/, '').replace(/nonce="[^"]*"/g, '');
    assert.equal(limpio(conCookie.html), limpio(sinCookie.html));
  },
);

caso(
  'un dominio que no es de ningún gimnasio no arma nada (el navegador muestra "no encontrado")',
  async () => {
    const { estado, html } = await pedir(puerto, '/', `otro.localhost:${puerto}`);
    assert.equal(estado, 200);
    assert.ok(!html.includes('og:image'));
    assert.ok(!html.includes('Gym Norte'));
  },
);

caso('un Host con caracteres raros no se reenvía al backend', async () => {
  pedidosAlBackend.length = 0;
  await pedir(puerto, '/', 'gym-norte.localhost/../admin');
  assert.equal(pedidosAlBackend.length, 0);
});

caso('las demás rutas no se arman en el servidor ni llaman al backend', async () => {
  pedidosAlBackend.length = 0;
  const { estado, html } = await pedir(puerto, '/ingresar', HOST);
  assert.equal(estado, 200);
  assert.match(html, /<app-root><\/app-root>/);
  assert.equal(pedidosAlBackend.length, 0);
});

caso('si el backend no responde, igual se sirve la página (vacía) y no se cae', async () => {
  await new Promise((ok) => backend.close(ok));
  const { estado, html } = await pedir(puerto, '/', HOST);
  assert.equal(estado, 200);
  assert.ok(!html.includes('og:image'));
  const otra = await pedir(puerto, '/', HOST);
  assert.equal(otra.estado, 200);
});

let fallas = 0;
for (const { nombre, fn } of casos) {
  try {
    await fn();
    console.log(`  ✓ ${nombre}`);
  } catch (error) {
    fallas++;
    console.log(`  ✗ ${nombre}\n    ${error.message.split('\n').join('\n    ')}`);
  }
}
ssr.kill();
backend.close();
console.log(
  fallas
    ? `\n${fallas} de ${casos.length} fallaron`
    : `\n${casos.length} de ${casos.length} pasaron`,
);
process.exit(fallas ? 1 : 0);
