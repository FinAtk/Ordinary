import unittest
from transport_probe import check_values, restore_token, backup_success, selected, DOMAINS, LOCAL, restore_expectation
from differential_rules import variant, validate
from transport_probe import available, verify_payload_sizes, rejection, validate_payload_path

class TransportEvidenceTests(unittest.TestCase):
    def test_payload_path_allowlist(self):
        roots=["/data/user/0/com.android.localtransport/files/1","/data/user_de/0/com.android.localtransport/files/1","/cache/backup/1"]
        for root in roots:
            for domain in ("_full","_delta"):
                for kind in ("control","excluded","rootonly","externalonly"):
                    validate_payload_path(f"{root}/{domain}/org.ordinary.extraction.{kind}",roots)
        for bad in (roots[0]+"/_full/org.relay.home", roots[0]+"/_full/../org.ordinary.extraction.control",
                    roots[0]+"/_full/org.ordinary.extraction.control/extra","/tmp/_full/org.ordinary.extraction.control"):
            with self.assertRaises(RuntimeError):
                validate_payload_path(bad,roots)
    def test_payload_absence(self):
        verify_payload_sizes(0,0,False)
        verify_payload_sizes(50,0,True)
        for full,delta,expected in ((1,0,False),(0,1,False),(0,0,True),(3,1,True),(-1,0,False)):
            with self.assertRaises(RuntimeError):
                verify_payload_sizes(full,delta,expected)
    def test_rejection_requires_exact_result(self):
        pkg="org.ordinary.extraction.excluded"
        line=f"Package {pkg} with result: Transport rejected package because it wasn't able to process it at the time"
        self.assertTrue(rejection(line+"\nBackup finished with result: Success",pkg))
        self.assertFalse(rejection(line+"\nBackup finished with result: Failed",pkg))
        self.assertFalse(rejection(line+"\n"+line+"\nBackup finished with result: Success",pkg))
    def test_exact_domain_match(self):
        check_values(dict.fromkeys(DOMAINS,"match"),"match")
        check_values(dict.fromkeys(DOMAINS,"absent"),"absent")
    def test_missing_extra_wrong_domain(self):
        valid=dict.fromkeys(DOMAINS,"match")
        for data in ({k:v for k,v in valid.items() if k!="root"},
                     {**valid,"unknown":"match"}, {**valid,"root":"absent"}, {**valid,"root":"different"}):
            with self.assertRaises(RuntimeError):
                check_values(data,"match")
    def test_restore_token(self):
        self.assertEqual(restore_token("  1 : Local disk image\n"),"1")
        for output in ("","0 : Local disk image","1 : first\n2 : second","no restore sets"):
            with self.assertRaises(RuntimeError):
                restore_token(output)
    def test_backup_result(self):
        pkg="org.ordinary.extraction.control"
        backup_success(f"Package {pkg} with result: Success\nBackup finished with result: Success",pkg)
        for output in ("",f"Package {pkg} with result: Backup is not allowed",
                       f"Package {pkg} with result: Success\nBackup finished with result: Failed",
                       "Package other with result: Success\nBackup finished with result: Success"):
            with self.assertRaises(RuntimeError):
                backup_success(output,pkg)
    def test_selected_transport(self):
        self.assertEqual(selected("  other\n  * "+LOCAL),[LOCAL])
        self.assertNotEqual(selected("  "+LOCAL+"\n  * other"),[LOCAL])
    def test_transport_availability(self):
        self.assertEqual(available("No transports available."),set())
        self.assertEqual(available("  "+LOCAL),{LOCAL})
        self.assertEqual(available("  * "+LOCAL),{LOCAL})
        self.assertEqual(available("  * "+LOCAL+"Other"),set())
    def test_complementary_expectations(self):
        a,b=restore_expectation("rootonly"),restore_expectation("externalonly")
        self.assertEqual({d for d in DOMAINS if a[d]=="match"},{"root"})
        self.assertEqual({d for d in DOMAINS if b[d]=="match"},{"external"})
        self.assertTrue(all(a[d]=="absent" or b[d]=="absent" for d in DOMAINS))
        check_values(a,a)
        with self.assertRaises(RuntimeError):
            check_values(dict.fromkeys(DOMAINS,"absent"),a)
    def test_actual_source_variants(self):
        from pathlib import Path
        for name,modern in (("ordinary_backup_rules.xml",False),("ordinary_data_extraction_rules.xml",True)):
            original=(Path("app/src/main/res/xml")/name).read_text()
            for kind,domain in (("rootonly","root"),("externalonly","external")):
                with self.subTest(rule=name,kind=kind):
                    changed=variant(original,modern,kind)
                    validate(changed,modern,domain)
                    self.assertEqual(len(original.splitlines())-len(changed.splitlines()),2 if modern else 1)
                    with self.assertRaises(ValueError):
                        variant(changed,modern,kind)
    def test_backup_success_not_substring(self):
        pkg="org.ordinary.extraction.control"
        with self.assertRaises(RuntimeError):
            backup_success(f"Package {pkg} with result: Success but refused\nBackup finished with result: Success",pkg)
        with self.assertRaises(RuntimeError):
            backup_success(f"Package {pkg} with result: Success\nPackage {pkg} with result: Failed\nBackup finished with result: Success",pkg)

if __name__=="__main__":
    unittest.main()
