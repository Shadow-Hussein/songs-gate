//! The play queue: order, shuffle and repeat.

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum Repeat {
    #[default]
    Off,
    All,
    One,
}

impl Repeat {
    pub fn cycle(self) -> Repeat {
        match self {
            Repeat::Off => Repeat::All,
            Repeat::All => Repeat::One,
            Repeat::One => Repeat::Off,
        }
    }
    pub fn as_int(self) -> i32 {
        self as i32
    }
}

#[derive(Default, Clone)]
pub struct Queue {
    ids: Vec<String>,
    order: Vec<usize>,
    pos: usize,
    pub shuffle: bool,
    pub repeat: Repeat,
    seed: u64,
}

impl Queue {
    pub fn set(&mut self, ids: Vec<String>, start: usize) {
        self.ids = ids;
        self.rebuild(start);
    }

    pub fn current(&self) -> Option<&str> {
        self.order.get(self.pos).map(|&i| self.ids[i].as_str())
    }

    pub fn len(&self) -> usize {
        self.ids.len()
    }

    /// The ids in the order they play, and the position of the current one.
    pub fn in_order(&self) -> (Vec<String>, usize) {
        (self.order.iter().map(|&i| self.ids[i].clone()).collect(), self.pos)
    }

    /// Makes the song at play position `at` the current one.
    pub fn jump(&mut self, at: usize) -> Option<String> {
        if at >= self.order.len() {
            return None;
        }
        self.pos = at;
        self.current().map(str::to_string)
    }

    /// Takes the song at play position `at` out of the queue. The current song stays.
    pub fn remove(&mut self, at: usize) {
        if at >= self.order.len() || at == self.pos {
            return;
        }
        let k = self.order.remove(at);
        self.ids.remove(k);
        for i in &mut self.order {
            if *i > k {
                *i -= 1;
            }
        }
        if at < self.pos {
            self.pos -= 1;
        }
    }

    /// Adds songs right after the current one (`next`) or at the end of the queue, keeping the
    /// order of everything already queued, shuffled or not.
    pub fn enqueue(&mut self, ids: Vec<String>, next: bool) {
        let n = ids.len();
        if n == 0 {
            return;
        }
        if self.order.is_empty() {
            self.set(ids, 0);
            return;
        }
        // Where they go in the list, so turning shuffle off later still plays them in that place.
        let k = if next { self.order[self.pos] + 1 } else { self.ids.len() };
        self.ids.splice(k..k, ids);
        for i in &mut self.order {
            if *i >= k {
                *i += n;
            }
        }
        let at = if next { self.pos + 1 } else { self.order.len() };
        self.order.splice(at..at, k..k + n);
    }

    /// Empties the queue except for the current song, which plays to its end.
    pub fn clear(&mut self) {
        let cur = self.current().map(str::to_string);
        self.ids = cur.into_iter().collect();
        self.order = (0..self.ids.len()).collect();
        self.pos = 0;
    }

    /// Empties the queue, the current song too. Shuffle and repeat stay as they are.
    pub fn clear_all(&mut self) {
        self.ids.clear();
        self.order.clear();
        self.pos = 0;
    }

    /// Moves forward. `auto` is true when the track ended by itself (repeat-one replays it).
    pub fn next(&mut self, auto: bool) -> Option<String> {
        if self.ids.is_empty() {
            return None;
        }
        if auto && self.repeat == Repeat::One {
            return self.current().map(str::to_string);
        }
        if self.pos + 1 < self.order.len() {
            self.pos += 1;
        } else if self.repeat != Repeat::Off || !auto {
            if self.shuffle {
                let first = self.order[0];
                self.rebuild_shuffled(first);
            }
            self.pos = 0;
            if auto && self.repeat == Repeat::Off {
                return None;
            }
        } else {
            return None;
        }
        self.current().map(str::to_string)
    }

    pub fn prev(&mut self) -> Option<String> {
        if self.ids.is_empty() {
            return None;
        }
        if self.pos > 0 {
            self.pos -= 1;
        } else if self.repeat == Repeat::All {
            self.pos = self.order.len() - 1;
        }
        self.current().map(str::to_string)
    }

    pub fn set_shuffle(&mut self, on: bool) {
        self.shuffle = on;
        let cur = self.order.get(self.pos).copied().unwrap_or(0);
        self.rebuild(cur);
    }

    /// Drops ids that no longer exist, keeping the current track if it is still there.
    pub fn retain(&mut self, keep: impl Fn(&str) -> bool) {
        let cur = self.current().map(str::to_string);
        let ids: Vec<String> = self.ids.iter().filter(|i| keep(i)).cloned().collect();
        let start = cur.and_then(|c| ids.iter().position(|i| *i == c)).unwrap_or(0);
        self.ids = ids;
        self.rebuild(start);
    }

    fn rebuild(&mut self, start: usize) {
        if self.ids.is_empty() {
            self.order.clear();
            self.pos = 0;
            return;
        }
        let start = start.min(self.ids.len() - 1);
        if self.shuffle {
            self.rebuild_shuffled(start);
        } else {
            self.order = (0..self.ids.len()).collect();
            self.pos = start;
        }
    }

    /// `first` plays first, the rest in random order.
    fn rebuild_shuffled(&mut self, first: usize) {
        let mut rest: Vec<usize> = (0..self.ids.len()).filter(|&i| i != first).collect();
        for i in (1..rest.len()).rev() {
            let j = (self.rand() % (i as u64 + 1)) as usize;
            rest.swap(i, j);
        }
        self.order = std::iter::once(first).chain(rest).collect();
        self.pos = 0;
    }

    fn rand(&mut self) -> u64 {
        if self.seed == 0 {
            self.seed = songsgate_core::now_ms() as u64 | 1;
        }
        // xorshift64
        let mut x = self.seed;
        x ^= x << 13;
        x ^= x >> 7;
        x ^= x << 17;
        self.seed = x;
        x
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn ids(n: usize) -> Vec<String> {
        (0..n).map(|i| i.to_string()).collect()
    }

    #[test]
    fn clear_all_empties_the_queue() {
        let mut q = Queue { shuffle: true, repeat: Repeat::All, ..Queue::default() };
        q.set(ids(3), 1);
        let saved = q.clone();
        q.clear_all();
        assert_eq!(q.current(), None);
        assert_eq!(q.len(), 0);
        assert_eq!(q.next(false), None);
        assert!(q.shuffle);
        assert_eq!(q.repeat, Repeat::All);
        // Undo puts the saved copy back.
        q = saved;
        assert_eq!(q.current(), Some("1"));
        assert_eq!(q.len(), 3);
    }

    #[test]
    fn plays_in_order_and_stops() {
        let mut q = Queue::default();
        q.set(ids(3), 1);
        assert_eq!(q.current(), Some("1"));
        assert_eq!(q.next(true).as_deref(), Some("2"));
        assert_eq!(q.next(true), None);
        assert_eq!(q.prev().as_deref(), Some("1"));
    }

    #[test]
    fn repeat_modes() {
        let mut q = Queue::default();
        q.set(ids(2), 1);
        q.repeat = Repeat::One;
        assert_eq!(q.next(true).as_deref(), Some("1"));
        assert_eq!(q.next(false).as_deref(), Some("0"), "skipping moves on even in repeat-one");
        q.repeat = Repeat::All;
        assert_eq!(q.next(true).as_deref(), Some("1"));
        assert_eq!(q.next(true).as_deref(), Some("0"));
    }

    #[test]
    fn jump_remove_and_clear() {
        let mut q = Queue::default();
        q.set(ids(5), 2);
        q.remove(2);
        assert_eq!(q.current(), Some("2"), "the current song can't be removed");
        q.remove(0);
        assert_eq!(q.in_order(), (vec!["1".into(), "2".into(), "3".into(), "4".into()], 1));
        q.remove(3);
        assert_eq!(q.in_order().0, vec!["1", "2", "3"]);
        assert_eq!(q.jump(2).as_deref(), Some("3"));
        assert_eq!(q.next(true), None);
        q.clear();
        assert_eq!(q.in_order(), (vec!["3".into()], 0));
        assert_eq!(q.next(true), None);
        let mut empty = Queue::default();
        empty.clear();
        assert_eq!(empty.current(), None);
    }

    #[test]
    fn enqueue_next_and_last() {
        let s = |v: &[&str]| v.iter().map(|x| x.to_string()).collect::<Vec<_>>();
        let mut q = Queue::default();
        q.enqueue(s(&["a"]), true);
        assert_eq!(q.in_order(), (s(&["a"]), 0), "an empty queue just takes them");
        q.set(ids(3), 1);
        q.enqueue(s(&["x", "y"]), true);
        q.enqueue(s(&["z"]), false);
        assert_eq!(q.in_order(), (s(&["0", "1", "x", "y", "2", "z"]), 1));
        assert_eq!(q.next(true).as_deref(), Some("x"));
        q.enqueue(s(&["w"]), true);
        assert_eq!(q.in_order().0, s(&["0", "1", "x", "w", "y", "2", "z"]));
    }

    #[test]
    fn enqueue_while_shuffled() {
        let mut q = Queue::default();
        q.set(ids(6), 2);
        q.set_shuffle(true);
        q.jump(3);
        let (before, pos) = q.in_order();
        q.enqueue(vec!["n".into()], true);
        q.enqueue(vec!["e".into()], false);
        let mut expected = before.clone();
        expected.insert(pos + 1, "n".into());
        expected.push("e".into());
        assert_eq!(q.in_order(), (expected, pos));
        // Shuffle off: "n" follows the current song in the list too.
        let cur = q.current().unwrap().to_string();
        q.set_shuffle(false);
        let (list, p) = q.in_order();
        assert_eq!(list[p], cur);
        assert_eq!(list[p + 1], "n");
        assert_eq!(list.last().map(String::as_str), Some("e"));
    }

    #[test]
    fn remove_keeps_shuffled_order() {
        let mut q = Queue::default();
        q.set(ids(8), 3);
        q.set_shuffle(true);
        let (before, _) = q.in_order();
        q.jump(4);
        q.remove(2);
        let (after, pos) = q.in_order();
        let mut expected = before.clone();
        expected.remove(2);
        assert_eq!(after, expected);
        assert_eq!(after[pos], before[4]);
    }

    #[test]
    fn shuffle_keeps_current_first_and_covers_all() {
        let mut q = Queue::default();
        q.set(ids(10), 4);
        q.set_shuffle(true);
        assert_eq!(q.current(), Some("4"));
        let mut seen = vec![q.current().unwrap().to_string()];
        while let Some(n) = q.next(true) {
            seen.push(n);
        }
        seen.sort();
        assert_eq!(seen, {
            let mut v = ids(10);
            v.sort();
            v
        });
    }
}
