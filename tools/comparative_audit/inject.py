import json
from zipfile import ZipFile, ZIP_DEFLATED
import sys
official,compiled,output=sys.argv[1:]
with ZipFile(official) as base, ZipFile(compiled) as audit, ZipFile(output,'w',ZIP_DEFLATED) as out:
    forge='br/com/residenciasaldeoes/mixin/ComparativeTickClock.class' in audit.namelist()
    for name in base.namelist():
        if forge and name in ('residencias.mixins.json','residencias.refmap.json'):
            if name.endswith('mixins.json'):
                table=json.loads(base.read(name))
                table['mixins'].append('ComparativeTickClock')
                out.writestr(name,json.dumps(table))
            else:
                table=json.loads(base.read(name))
                extra=json.loads(audit.read(name))
                for key, value in extra['mappings'].items():
                    if key.endswith('ComparativeTickClock'):table['mappings'][key]=value
                for namespace, classes in extra['data'].items():
                    for key, value in classes.items():
                        if key.endswith('ComparativeTickClock'):
                            table['data'].setdefault(namespace,{})[key]=value
                out.writestr(name,json.dumps(table))
        else:
            out.writestr(name,base.read(name))
    for name in audit.namelist():
        if '/ComparativeCityAudit' in name or '/FinalAuditScenarios' in name or name.endswith('/ComparativeTickClock.class'):
            out.writestr(name,audit.read(name))
