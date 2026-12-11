use std::cmp::Ordering;

/// A record's version: `(updated_at, updated_by)`.
pub type Version<'a> = (i64, &'a str);

/// Last writer wins: should `remote` replace `local`?
pub fn should_apply(local: Option<Version<'_>>, remote: Version<'_>) -> bool {
    match local {
        None => true,
        Some(l) => compare(remote, l) == Ordering::Greater,
    }
}

fn compare(a: Version<'_>, b: Version<'_>) -> Ordering {
    a.0.cmp(&b.0).then_with(|| a.1.as_bytes().cmp(b.1.as_bytes()))
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;

    pub fn vectors() -> serde_json::Value {
        let path = concat!(env!("CARGO_MANIFEST_DIR"), "/../../docs/test-vectors/merge.json");
        serde_json::from_str(&std::fs::read_to_string(path).expect("read merge.json")).unwrap()
    }

    #[test]
    fn merge_vectors() {
        let v = vectors();
        let cases = v["cases"].as_array().unwrap();
        assert!(!cases.is_empty());
        for case in cases {
            let local = case["local"].as_object().map(|o| {
                (o["updated_at"].as_i64().unwrap(), o["updated_by"].as_str().unwrap())
            });
            let r = &case["remote"];
            let remote = (r["updated_at"].as_i64().unwrap(), r["updated_by"].as_str().unwrap());
            assert_eq!(
                should_apply(local, remote),
                case["apply"].as_bool().unwrap(),
                "{}",
                case["name"]
            );
        }
    }
}
