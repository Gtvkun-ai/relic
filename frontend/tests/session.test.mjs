import { test, beforeEach } from 'node:test'
import assert from 'node:assert/strict'
import { authenticatedFetch, readSession, saveSession, clearSession, sessionExpiresAt, SESSION_EXPIRED } from '../src/auth.ts'
let store, events
beforeEach(() => {
  store=new Map(); events=[]
  globalThis.sessionStorage={getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)}
  globalThis.window=new EventTarget(); window.addEventListener(SESSION_EXPIRED,e=>events.push(e.detail))
  clearSession()
})
const auth=(accessToken,expiresInSeconds=60)=>({accessToken,expiresInSeconds,tokenType:'Bearer',account:{id:accessToken,email:'test@example.com',status:'ACTIVE',roles:['CUSTOMER']}})
const options=token=>({headers:{Authorization:`Bearer ${token}`}})
test('session lưu và khôi phục đúng token',()=>{const a=auth('a'); saveSession(a); assert.deepEqual(readSession(),a); assert.ok(sessionExpiresAt(a)>Date.now()); clearSession(); assert.equal(readSession(),null)})
test('401 token hiện tại phát sự kiện hết hạn',async()=>{saveSession(auth('a'));globalThis.fetch=async()=>new Response('',{status:401});await authenticatedFetch('/api',options('a'));assert.deepEqual(events,['a'])})
test('403 không đăng xuất',async()=>{saveSession(auth('a'));globalThis.fetch=async()=>new Response('',{status:403});await authenticatedFetch('/api',options('a'));assert.deepEqual(events,[])})
test('401 request cũ không xóa phiên mới',async()=>{saveSession(auth('a'));let finish;globalThis.fetch=()=>new Promise(resolve=>{finish=resolve});const pending=authenticatedFetch('/api',options('a'));saveSession(auth('b'));finish(new Response('',{status:401}));await pending;assert.deepEqual(events,[]);assert.equal(readSession().accessToken,'b')})
test('JWT hết hạn không gửi request',async()=>{saveSession(auth('a',-1));globalThis.fetch=()=>{throw new Error('must not fetch')};await assert.rejects(authenticatedFetch('/api',options('a')),/hết hạn/);assert.deepEqual(events,['a'])})
test('401 login không có Bearer không làm mất phiên',async()=>{saveSession(auth('a'));globalThis.fetch=async()=>new Response('',{status:401});await authenticatedFetch('/api',{});assert.deepEqual(events,[])})
