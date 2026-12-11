import base64, hashlib, json, os, sys, tempfile, time
from pathlib import Path
from unittest.mock import patch, Mock
from threading import Thread
from urllib.parse import urlsplit, parse_qs, urlencode
from urllib.request import urlopen
import jwt
from cryptography.hazmat.primitives.asymmetric import rsa
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'Python-to-APK-AI-Toolkit/projects/AndroidAppLauncher/app/src/main/python'))
import fk_chatgpt as client
key=rsa.generate_private_key(public_exponent=65537,key_size=2048)
now=lambda:int(time.time())
def flow(directory, corrupt=False):
    captured={}
    def browser(url):
        params={k:v[0] for k,v in parse_qs(urlsplit(url).query).items()}
        captured.update(params)
        def callback():
            address=params['redirect_uri']
            query=urlencode({'state':params['state'],'code':'dummy','client_id':'fk-local'})
            with urlopen(address+'?'+query, timeout=4) as response:
                assert response.status==200
        Thread(target=callback).start()
    def exchange(url,*,data,**opts):
        assert base64.urlsafe_b64encode(hashlib.sha256(data['code_verifier'].encode()).digest()).decode().rstrip('=')==captured['code_challenge']
        assert data['client_id']=='fk-local' and data['redirect_uri']==captured['redirect_uri']
        nonce='incorrect' if corrupt else captured['nonce']
        token=jwt.encode(dict(sub='sample',iss=client.ISSUER,aud='fk-local',nonce=nonce,exp=now()+180),key,algorithm='RS256')
        response=Mock()
        response.json.return_value=dict(access_token='fixture',scope=client.SCOPE,expires_in=180,id_token=token)
        return response
    with patch.object(client.requests,'post',side_effect=exchange),patch.object(jwt,'PyJWKClient') as keys:
        keys.return_value.get_signing_key_from_jwt.return_value.key=key.public_key()
        return client.sign_in(directory,browser)
with tempfile.TemporaryDirectory() as d:
    assert flow(d)=='Connected'
    assert client.headers()['Authorization']=='Bearer fixture'
    assert 'fixture' not in (Path(d)/'fk-registration.json').read_text()
    try:flow(d,True)
    except RuntimeError as err:assert str(err)=='Account validation failed'
    else:raise AssertionError('Invalid identity accepted')
    for mode in ('work','image'):
        response=Mock()
        response.__enter__=Mock(return_value=response);response.__exit__=Mock(return_value=False)
        events=[{'type':'response.output_text.delta','delta':'Hello FK'}]
        if mode=='image':
            events.append({'type':'response.output_item.done','item':{'type':'image_generation_call','result':base64.b64encode(b'\x89PNG\r\n\x1a\nfixture').decode()}})
        events.append({'type':'response.completed'})
        response.iter_lines.return_value=[b'data: '+json.dumps(event).encode() for event in events]
        with patch.object(client.requests,'post',return_value=response) as post:
            name=str(Path(d)/'result.png')
            result=client.ask('sample-model','hello',mode,name,'["previous","reply"]')
            assert post.call_args.kwargs['json']['input'][1]['role']=='assistant'
            assert result==(name if mode=='image' else 'Hello FK')
    client.disconnect(d)
    try:client.headers()
    except RuntimeError:pass
    else:raise AssertionError('Session was not cleared')
print('Passed local browser callback, PKCE, signed identity, nonce rejection, conversation context, streamed text/image handling, disconnect.')
