/* 手机悬浮窗的"世界"模拟器 —— A 方案：贴边爬
   这段逻辑接下来会 1:1 翻成 Kotlin，Android 那边用同一个状态机移动窗口。
   渲染层只负责演：idle / walk / fall。

   关键设计：窗口是【正方形】，边长 = 角色高度。
   这样旋转 90° 时视觉框不变，贴墙时位置不会跳，Kotlin 那边也少一堆换算。 */
(() => {
  const petEl = document.getElementById('pet');
  const ASPECT = 260 / 200;      // 渲染层 viewBox 高宽比
  const SPEED_K = 0.62;          // 每秒走几个身位
  const GRAVITY = 2600;
  const REST = 0.44;             // 落地弹性
  const MAX_BOUNCE = 3;

  let world = { L: 0, T: 0, R: 0, B: 0 };
  let ratio = 0.28;              // 角色宽度占屏宽
  let S = 0;                     // 正方形窗口边长（= 角色高度）
  let edge = 'floor';            // floor | right | left
  let state = 'idle';            // idle | walk | peek | fall | dizzy
  let cx = 0, cy = 0, rot = 0;
  let dir = 1, vy = 0, vx = 0, spin = 0, bounces = 0;
  let timer = 1500, peek = 0, dizzy = 0, tAcc = 0;
  let walkLeft = 0;          // 这一段还能走多久，走完自己决定掉头还是站住
  let last = 0, lastMode = '';

  const normRot = (r) => ((r + 180) % 360 + 360) % 360 - 180;

  function drive(msg) {
    try { petEl.contentWindow.postMessage(msg, '*'); } catch { /* 还没加载完 */ }
  }

  function measure() {
    const vw = window.innerWidth, vh = window.innerHeight;
    world = { L: 4, T: 54, R: vw - 4, B: vh - 34 };   // 模拟状态栏 / 手势条
    const roleW = vw * ratio;                          // 角色实际宽度
    S = Math.round(roleW * ASPECT);                    // 正方形窗口边长
    petEl.style.width = S + 'px';
    petEl.style.height = S + 'px';

    const minX = world.L + S / 2, maxX = world.R - S / 2;
    cx = Math.min(Math.max(cx || minX, minX), maxX);
    if (edge === 'floor') cy = world.B - S / 2;
    else if (edge === 'right') cx = world.R - S / 2;
    else if (edge === 'left') cx = world.L + S / 2;
    place();
  }

  function place() {
    petEl.style.left = (cx - S / 2) + 'px';
    petEl.style.top = (cy - S / 2) + 'px';
    petEl.style.transform = 'rotate(' + rot.toFixed(1) + 'deg)';
    const m = state === 'fall' ? 'fall' : state === 'walk' ? 'walk' : 'idle';
    if (m !== lastMode) { lastMode = m; drive({ mode: m, facing: dir }); }
  }

  function toFloor() {
    edge = 'floor';
    rot = 0;
    cy = world.B - S / 2;
  }

  function toWall(side) {
    edge = side;
    state = 'walk';
    dir = 1;
    rot = side === 'right' ? -90 : 90;
    cx = side === 'right' ? world.R - S / 2 : world.L + S / 2;
    cy = world.B - S / 2;
    walkLeft = 4000;
  }

  function corner(side) {
    if (Math.random() < 0.62) toWall(side);
    else { dir *= -1; state = 'walk'; }
  }

  function startFall() {
    state = 'fall';
    vy = 40;
    // 往屏幕内侧倒，别贴着墙直直掉
    const inward = cx < (world.L + world.R) / 2 ? 1 : -1;
    vx = inward * (40 + Math.random() * 70);
    spin = (Math.random() < 0.5 ? -1 : 1) * (220 + Math.random() * 180);
    bounces = 0;
  }

  function stepWalk(dt) {
    const speed = S * SPEED_K * 0.78;   // 正方形窗口比角色宽，按视觉宽折算
    if (edge === 'floor') {
      cx += dir * speed * dt;
      walkLeft -= dt * 1000;
      // 没走到墙也可能折返：随机掉头，或者干脆站住看会儿
      if (walkLeft <= 0) {
        if (Math.random() < 0.45) {
          state = 'idle';
          timer = 800 + Math.random() * 1800;
          return;
        }
        dir *= -1;
        walkLeft = 1500 + Math.random() * 3000;
      }
      if (cx <= world.L + S / 2) { cx = world.L + S / 2; corner('left'); }
      else if (cx >= world.R - S / 2) { cx = world.R - S / 2; corner('right'); }
    } else {
      cy -= speed * dt;
      if (cy <= world.T + S / 2) {
        cy = world.T + S / 2;
        state = 'peek';          // 爬到顶，先探个头
        peek = 0.45;
      }
    }
  }

  function stepFall(dt) {
    vy += GRAVITY * dt;
    cy += vy * dt;
    cx += vx * dt;
    rot += spin * dt;

    const minX = world.L + S / 2, maxX = world.R - S / 2;
    if (cx < minX) { cx = minX; vx = Math.abs(vx) * 0.55; spin *= -0.6; }
    if (cx > maxX) { cx = maxX; vx = -Math.abs(vx) * 0.55; spin *= -0.6; }

    const floorY = world.B - S / 2;
    if (cy >= floorY) {
      cy = floorY;
      const hit = Math.abs(vy);
      if (hit > 300 && bounces < MAX_BOUNCE) {
        vy = -hit * REST;
        vx *= 0.6;
        spin *= 0.5;
        bounces++;
        drive({ action: 'land', impact: Math.min(1, hit / 1500) });
      } else {
        vy = 0;
        vx = 0;
        rot = normRot(rot);
        state = 'dizzy';
        dizzy = 1;
        tAcc = 0;
        drive({ action: 'land', impact: 0.95 });
      }
    }
  }

  function step(dt) {
    if (state === 'peek') {
      peek -= dt;
      if (peek <= 0) startFall();
    } else if (state === 'fall') {
      stepFall(dt);
    } else if (state === 'dizzy') {
      dizzy -= dt * 1.45;
      tAcc += dt;
      rot = rot * (1 - dt * 6) + Math.sin(tAcc * 22) * 5.5 * Math.max(0, dizzy);
      if (dizzy <= 0) {
        rot = 0;
        state = 'idle';
        toFloor();
        timer = 1600 + Math.random() * 2400;
        dir = Math.random() < 0.5 ? 1 : -1;
      }
    } else if (state === 'idle') {
      timer -= dt * 1000;
      if (timer <= 0) {
        state = 'walk';
        if (edge === 'floor' && Math.random() < 0.5) dir *= -1;
        walkLeft = 1500 + Math.random() * 3000;   // 每段长度随机，别每次走满全程
      }
    } else if (state === 'walk') {
      stepWalk(dt);
    }
    place();
  }

  function loop(t) {
    const dt = Math.min(0.05, (t - last) / 1000) || 0.016;
    last = t;
    step(dt);
    requestAnimationFrame(loop);
  }

  document.querySelectorAll('#sizes button').forEach((b) => {
    b.addEventListener('click', () => {
      document.querySelectorAll('#sizes button').forEach((x) => x.classList.remove('on'));
      b.classList.add('on');
      ratio = Number(b.dataset.r);
      measure();
    });
  });

  window.addEventListener('resize', measure);
  window.addEventListener('orientationchange', () => setTimeout(measure, 250));

  // 调试/截图用
  window.__petSim = () => ({
    edge, state, mode: lastMode,
    cx: Math.round(cx), cy: Math.round(cy), rot: Math.round(rot), S
  });
  window.__forceWall = (side) => toWall(side);
  window.__jumpTop = () => { if (edge !== 'floor') cy = world.T + S / 2 + 2; };

  measure();
  cx = world.R - S / 2 - 12;
  toFloor();
  place();
  requestAnimationFrame((t) => { last = t; loop(t); });
})();
