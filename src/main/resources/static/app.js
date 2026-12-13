'use strict';
const $ = id => document.getElementById(id);
const stages = ['Applied','Assessment','Interview','Offer','Closed'];
let jobs = [], registering = false, editing, timer, refreshing;
for (const stage of stages) {
  $('stage').add(new Option(stage,stage));
  $('filter').add(new Option(stage,stage));
}

function notify(error) {
  $('notice').textContent = error.message;
  $('notice').hidden = false;
  clearTimeout(timer);
  timer = setTimeout(() => $('notice').hidden = true,4500);
}
function signedOut() {
  $('modal').close();
  $('board').hidden = true;
  $('gate').hidden = false;
  $('email').textContent = '';
  $('search').value = $('filter').value = '';
  jobs = [];
  render();
}

async function api(path,method='GET',data,retry=true) {
  const response = await fetch('/api/'+path,{
    method,headers:{'X-Shortlist':'1','Content-Type':'application/json'},
    body:JSON.stringify(data)
  });
  if (response.status===401 && retry && (path==='auth/me' || path.startsWith('jobs'))) {
    try {
      refreshing ??= api('auth/refresh','POST',undefined,false).finally(()=>refreshing=null);
      await refreshing;
    } catch (error) {
      signedOut();
      throw error;
    }
    return api(path,method,data,false);
  }
  if (!response.ok) {
    const messages = {400:'Check the fields. Passwords must be 10 characters or longer and at most 72 bytes.',
      401:path==='auth/login'?'Email or password is incorrect.':'Please sign in again.',
      409:'This email is already registered. Try signing in.',404:'Application no longer available.'};
    const error = new Error(messages[response.status] || 'Request failed. Please try again.');
    error.status = response.status;
    throw error;
  }
  return response.status===204 ? null : response.json();
}

$('switchMode').onclick = () => {
  registering = !registering;
  $('heading').textContent = registering?'Create account':'Welcome back';
  $('intro').textContent = registering?'Start tracking your applications.':'Sign in to your placement tracker.';
  $('submitAuth').textContent = registering?'Create account  →':'Sign in  →';
  $('question').textContent = registering?'Already registered?':'New to Shortlist?';
  $('switchMode').textContent = registering?'Sign in':'Create account';
  $('password').autocomplete = registering?'new-password':'current-password';
  $('notice').hidden = true;
};
async function enter(user) {
  $('email').textContent = user.email;
  $('gate').hidden = true;
  $('board').hidden = false;
  $('notice').hidden = true;
  await load();
}
$('credentials').onsubmit = async event => {
  event.preventDefault();
  $('submitAuth').disabled = true;
  try {
    const data = Object.fromEntries(new FormData(event.target));
    const profile = await api(registering?'auth/register':'auth/login','POST',data);
    $('credentials').reset();
    if (registering) $('switchMode').click();
    await enter(profile);
  } catch(error) { notify(error); }
  finally { $('submitAuth').disabled = false; }
};
$('logout').onclick = async () => {
  try { await api('auth/logout','POST'); signedOut(); }
  catch(error) { notify(error); }
};

async function load() {
  jobs = await api('jobs');
  render();
}
function element(tag,cls,value) {
  const node = document.createElement(tag);
  node.className = cls;
  node.textContent = value;
  return node;
}
function render() {
  $('stats').replaceChildren();
  for (const [label,stage] of [['Total applications',null],['Assessments','Assessment'],['Interviews','Interview'],['Offers','Offer']]) {
    const card = element('div','card',label);
    card.append(element('strong','',jobs.filter(j=>!stage || j.stage===stage).length));
    $('stats').append(card);
  }
  const list = $('list');
  list.replaceChildren();
  const q = $('search').value.trim().toLowerCase();
  for (const j of jobs) {
    if ($('filter').value && j.stage!==$('filter').value) continue;
    if (!(j.company+' '+j.role).toLowerCase().includes(q)) continue;
    const row = element('article','entry','');
    const details = element('div','details','');
    details.append(element('strong','',j.company),element('span','',j.role+' · '+j.applied));
    const edit = element('button','quiet','Edit');
    edit.onclick = () => openForm(j);
    const remove = element('button','link','Delete');
    remove.onclick = async () => {
      if (!confirm('Delete your application to '+j.company+'?')) return;
      try { await api('jobs/'+j.id,'DELETE'); await load(); }
      catch(error) { notify(error); }
    };
    row.append(details,element('span','badge '+j.stage,j.stage),edit,remove);
    list.append(row);
  }
  if (!list.children.length) list.append(element('div','empty',jobs.length?
    'No matches. Try another search or stage.':'Add your first application to start tracking your progress.'));
}
$('search').oninput = $('filter').onchange = render;
function openForm(item) {
  editing = item?.id;
  $('title').textContent = editing?'Edit application':'Add application';
  $('formError').textContent = '';
  const today = new Date();
  today.setMinutes(today.getMinutes()-today.getTimezoneOffset());
  $('job').reset();
  const values = item || {applied:today.toISOString().slice(0,10)};
  for (const name of ['company','role','stage','applied']) {
    if (values[name]) $('job').elements.namedItem(name).value = values[name];
  }
  $('modal').showModal();
}
$('add').onclick = () => openForm();
$('cancel').onclick = () => $('modal').close();
$('job').onsubmit = async event => {
  event.preventDefault();
  const data = Object.fromEntries(new FormData(event.target));
  const save = event.submitter;
  save.disabled = true;
  try {
    await api(editing?'jobs/'+editing:'jobs',editing?'PUT':'POST',data);
    $('modal').close();
    await load();
  } catch(error) {
    if ($('modal').open) $('formError').textContent = 'Check the application fields and try again.';
    else notify(error);
  } finally { save.disabled = false; }
};
api('auth/me').then(enter).catch(error=>{ if (error.status!==401) notify(error); });
