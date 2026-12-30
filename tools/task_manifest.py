# SPDX-License-Identifier: GPL-3.0-or-later
"""Shared source and packaged-manifest constraints for user-started background tasks."""

ANDROID = '{http://schemas.android.com/apk/res/android}'
PERMISSIONS = {'android.permission.' + name for name in (
    'FOREGROUND_SERVICE', 'FOREGROUND_SERVICE_MEDIA_PROCESSING', 'FOREGROUND_SERVICE_DATA_SYNC',
    'POST_NOTIFICATIONS', 'WAKE_LOCK',
)}


def valid_task_service(application, packaged=False):
    expected = ('org.fossedit.app' if packaged else '') + '.TaskService'
    services = application.findall('service')
    if len(services) != 1 or services[0].get(ANDROID + 'name') != expected:
        return False
    service = services[0]
    types = service.get(ANDROID + 'foregroundServiceType', '')
    if packaged and (types.startswith(('0x', '0X')) or types.isdecimal()):
        # API 36: ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING | ..._DATA_SYNC.
        try:
            correct_types = int(types, 0) == 0x2001
        except ValueError:
            return False
    else:
        correct_types = set(types.split('|')) == {'mediaProcessing', 'dataSync'}
    return (correct_types and service.get(ANDROID + 'exported') == 'false' and
            service.get(ANDROID + 'process') is None and service.find('intent-filter') is None)
