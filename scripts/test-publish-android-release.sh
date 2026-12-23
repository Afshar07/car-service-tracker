#!/usr/bin/env bash
# Offline tests: fake GitHub, git and curl; never touch a real repository/release.
set -euo pipefail
script="$(cd "$(dirname "$0")" && pwd)/publish-android-release.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
mkdir bin
cat > bin/mock <<'PY'
#!/usr/bin/env python3
import os,json,sys,pathlib
name=pathlib.Path(sys.argv[0]).name
args=sys.argv[1:]
case=os.environ['CASE']
with open(os.environ['LOG'],'a') as f: f.write(name+' '+repr(args)+'\n')
tag='v1.2.1'; sha='a'*40
draft={'id':73,'tag_name':tag,'draft':True,'assets':([{'name':'car-service-tracker-v1.2.1.apk','id':8}] if case=='resume' else [])}
if name=='git':
 if args[0]=='ls-remote' and case not in ['new','uploadfail']:
  print(sha+'\trefs/tags/'+tag)
 elif args[0]=='rev-parse': print('b'*40 if case=='wrongtag' else sha)
elif name=='gh':
 if '--paginate' in args:
  print(json.dumps([[] if case in ['new','uploadfail'] else [{**draft,'draft':case!='public'}]]))
 elif 'POST' in args:
  if any(s.endswith('/releases') for s in args): print(json.dumps(draft))
  else: print('{}')
 elif 'PATCH' in args:
  assert any(s.endswith('/releases/73') for s in args), args
  print(json.dumps({**draft,'draft':False,'html_url':'https://github.com/demo/repo/releases/tag/v1.2.1'}))
 elif 'DELETE' in args:
  assert any(s.endswith('/releases/assets/8') for s in args),args
 else: print(json.dumps(draft))
elif name=='curl':
 url=args[-1]; asset=url.split('?name=')[1]
 assert url.startswith('https://uploads.github.com/repos/demo/repo/releases/73/assets?name='),url
 if case=='uploadfail' and asset.endswith('.sha256'): sys.exit(22)
 print(json.dumps({'name':asset,'state':'uploaded','size':pathlib.Path(asset).stat().st_size}))
PY
chmod +x bin/mock
for n in git gh curl; do ln -s mock bin/$n; done
printf apk > car-service-tracker-v1.2.1.apk
printf checksum > car-service-tracker-v1.2.1.apk.sha256
for CASE in new resume public wrongtag uploadfail; do
 export CASE LOG="$PWD/$CASE.log"
 if PATH="$PWD/bin:$PATH" GH_TOKEN=dummy GITHUB_REPOSITORY=demo/repo GITHUB_SHA="$(printf 'a%.0s' {1..40})" RELEASE_TAG=v1.2.1 APK_PATH=car-service-tracker-v1.2.1.apk bash "$script" > "$CASE.out" 2>&1; then
   [[ "$CASE" == new || "$CASE" == resume ]] || { cat "$CASE.out"; exit 1; }
   grep -q PATCH "$LOG"
 else
   [[ "$CASE" == public || "$CASE" == wrongtag || "$CASE" == uploadfail ]] || { cat "$CASE.out"; exit 1; }
   ! grep -q PATCH "$LOG"
 fi
 echo "$CASE: PASS"
done
