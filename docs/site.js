const frames = [
  ['login', 'home', 'Entre no celular com o código que a Bambu enviou por e-mail.', 'Campo para o e-mail da conta Bambu.', 'Tela inicial com a opção de entrar com Bambu.'],
  ['dashboard', 'methods', 'No relógio, escolha “Entrar pelo celular”. No painel, toque em “Conectar relógio”.', 'Painel com o botão Conectar relógio.', 'Opção Entrar pelo celular.'],
  ['request', 'paired', 'Confira o pedido e toque em “Enviar ao meu relógio” antes que o tempo acabe.', 'Pedido do relógio com botão de envio e contagem regressiva.', 'Relógio aguardando a confirmação no celular.'],
  ['dashboard', 'printing', 'A A2L está em 68%. A previsão de término é 10h57.', 'Painel do Android com duas impressoras. A2L em 68% e A1 mini pronta.', 'Bloco do Wear OS com previsão para 10h57.']
];
const steps = [...document.querySelectorAll('[data-step]')];
const play = document.querySelector('#play');
const phone = document.querySelector('#phone');
const watch = document.querySelector('#watch');
const reduce = matchMedia('(prefers-reduced-motion: reduce)');
let timer;
function show(index) {
  const [mobile, wrist, caption, mobileAlt, wristAlt] = frames[index];
  phone.src = 'assets/phone-' + mobile + '.png';
  watch.src = 'assets/watch-' + wrist + '.png';
  phone.alt = mobileAlt;
  watch.alt = wristAlt;
  document.querySelector('#caption').textContent = caption;
  steps.forEach((button, i) => button.setAttribute('aria-pressed', String(index === i)));
  if (!reduce.matches) {
    [phone, watch].forEach(img => img.animate([{opacity: 0.25}, {opacity: 1}], {duration: 360}));
  }
}
function stop() {
  clearInterval(timer);
  timer = undefined;
  play.querySelector('span').textContent = 'Ver conexão';
  play.querySelector('path').setAttribute('d','M5 2L18 10L5 18Z');
}
steps.forEach((step, i) => step.addEventListener('click', () => { stop(); show(i); }));
play.addEventListener('click', () => {
  if (timer) return stop();
  let current = 0;
  show(current);
  play.querySelector('span').textContent = 'Pausar';
  play.querySelector('path').setAttribute('d','M4 2H8V18H4Z M12 2H16V18H12Z');
  if (matchMedia('(max-width: 800px)').matches) document.querySelector('#demo').scrollIntoView({block:'center'});
  timer = setInterval(() => {
    show(++current);
    if (current === frames.length - 1) stop();
  }, 4500);
});
