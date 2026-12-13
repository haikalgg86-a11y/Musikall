use crossbeam_queue::ArrayQueue;
use std::sync::Arc;

/// SPSC frame queue. `capacity_frames` is measured in interleaved sample frames.
pub struct AudioRingBuffer {
    queue: Arc<ArrayQueue<i16>>,
    channels: usize,
}

impl AudioRingBuffer {
    pub fn new(capacity_frames: usize, channels: usize) -> Self {
        let channels = channels.max(1);
        Self { queue: Arc::new(ArrayQueue::new(capacity_frames.max(1) * channels)), channels }
    }

    pub fn split(&self) -> (RingWriter, RingReader) {
        (RingWriter(self.queue.clone()), RingReader(self.queue.clone(), self.channels))
    }

    pub fn fill_ratio(&self) -> f32 {
        self.queue.len() as f32 / self.queue.capacity() as f32
    }
}

pub struct RingWriter(Arc<ArrayQueue<i16>>);
impl RingWriter {
    /// Writes whole interleaved frames only; returns frames accepted without waiting.
    pub fn write(&self, samples: &[i16], channels: usize) -> usize {
        let channels = channels.max(1);
        let count = samples.len().min(self.0.capacity().saturating_sub(self.0.len()));
        let count = count - count % channels;
        samples[..count].iter().take_while(|sample| self.0.push(**sample).is_ok()).count() / channels
    }
}

pub struct RingReader(Arc<ArrayQueue<i16>>, usize);
impl RingReader {
    /// Reads available whole frames and returns immediately, including on underrun.
    pub fn read(&self, output: &mut [i16]) -> usize {
        let count = output.len().min(self.0.len());
        let count = count - count % self.1;
        let mut read = 0;
        while read < count {
            match self.0.pop() { Some(sample) => { output[read] = sample; read += 1; }, None => break }
        }
        read / self.1
    }
}
