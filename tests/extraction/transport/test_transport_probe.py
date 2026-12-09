import unittest
from transport_probe import check_values, restore_token, backup_success, selected, DOMAINS, LOCAL

class TransportEvidenceTests(unittest.TestCase):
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
if __name__=="__main__":
    unittest.main()
