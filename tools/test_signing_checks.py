# SPDX-License-Identifier: GPL-3.0-or-later
import unittest
from sign_test_apk import check_certificate


class CertificateChecks(unittest.TestCase):
    def test_exactly_one_expected_signer(self):
        pin = 'a0' * 32
        line = 'Signer #1 certificate SHA-256 digest: ' + pin.upper() + '\n'
        check_certificate('Signer #1 certificate DN: CN=Test\n' + line + 'Signer #1 public key SHA-256 digest: ignored\n', pin)
        for wrong in ['', line.replace(pin.upper(), 'bf' * 32), line + line.replace('#1', '#2'), line.replace('certificate', 'public key')]:
            with self.assertRaises(ValueError):
                check_certificate(wrong, pin)
