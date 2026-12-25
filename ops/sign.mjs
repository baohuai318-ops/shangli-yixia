import {readFileSync,writeFileSync} from 'node:fs'
import {sign,createPublicKey,verify} from 'node:crypto'
const [, ,file,keyPath]=process.argv
const body=readFileSync(file)
const config=JSON.parse(body)
if(!Number.isSafeInteger(config.revision)||config.expires<=Date.now()/1000||body.length>65536)throw Error('Check revision, expiry and file size')
const key=readFileSync(keyPath)
const pub=createPublicKey(key)
if(pub.asymmetricKeyType!=='rsa'||pub.asymmetricKeyDetails.modulusLength<2048)throw Error('RSA key required')
const signature=sign('sha256',body,key)
if(!verify('sha256',body,pub,signature))throw Error('Signature check failed')
writeFileSync(file+'.sig',signature.toString('base64'))
console.log(pub.export({type:'spki',format:'der'}).toString('base64'))
