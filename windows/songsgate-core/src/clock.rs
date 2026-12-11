/// The value to stamp a local change with, given the last value this device used or saw.
pub fn stamp(last: i64, now: i64) -> i64 {
    now.max(last + 1)
}

/// The new `last` after seeing a remote record's `updated_at`.
pub fn observe(last: i64, remote: i64) -> i64 {
    last.max(remote)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::merge::tests::vectors;

    #[test]
    fn clock_vectors() {
        let v = vectors();
        for case in v["clock"].as_array().unwrap() {
            let got = stamp(case["last"].as_i64().unwrap(), case["now"].as_i64().unwrap());
            assert_eq!(got, case["stamp"].as_i64().unwrap(), "{}", case["name"]);
        }
    }

    #[test]
    fn observe_keeps_max() {
        assert_eq!(observe(5, 3), 5);
        assert_eq!(observe(5, 9), 9);
    }
}
