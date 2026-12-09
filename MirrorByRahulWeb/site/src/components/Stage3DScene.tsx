import { Component, type ReactNode, useEffect, useRef, useState } from 'react';
import { Canvas, useFrame } from '@react-three/fiber';
import { Float, RoundedBox } from '@react-three/drei';
import * as THREE from 'three';
import { MODE_SPECS, type CastModeKey } from '@/data/siteContent';

interface SceneProps {
  mode: CastModeKey;
  reducedMotion: boolean;
}

class CanvasErrorBoundary extends Component<
  { fallback: ReactNode; children: ReactNode },
  { hasError: boolean }
> {
  state = { hasError: false };
  static getDerivedStateFromError() {
    return { hasError: true };
  }
  render() {
    return this.state.hasError ? this.props.fallback : this.props.children;
  }
}

function detectWebGLSupport(): boolean {
  if (typeof document === 'undefined') return false;
  try {
    const canvas = document.createElement('canvas');
    const gl =
      canvas.getContext('webgl2', { failIfMajorPerformanceCaveat: true }) ||
      canvas.getContext('webgl2') ||
      canvas.getContext('webgl');
    return Boolean(gl);
  } catch {
    return false;
  }
}

function WirelessDiorama({ mode }: { mode: CastModeKey }) {
  const rootRef = useRef<THREE.Group>(null);
  const wave1Ref = useRef<THREE.Mesh>(null);
  const wave2Ref = useRef<THREE.Mesh>(null);
  const wave3Ref = useRef<THREE.Mesh>(null);
  const phoneRef = useRef<THREE.Group>(null);

  const targetRot = useRef({ x: 0.08, y: -0.18 });
  const accentHex = mode === 'hotspot' ? '#2ECC8F' : mode === 'mirror' ? '#F4DC8B' : '#E5B95C';

  useEffect(() => {
    targetRot.current =
      mode === 'cast'
        ? { x: 0.06, y: -0.16 }
        : mode === 'mirror'
          ? { x: -0.02, y: 0.22 }
          : { x: 0.14, y: 0.04 };
  }, [mode]);

  useFrame((state, delta) => {
    const dt = Math.min(delta, 0.05);
    const t = state.clock.elapsedTime;

    if (rootRef.current) {
      const px = state.pointer.x * 0.22;
      const py = state.pointer.y * 0.14;
      rootRef.current.rotation.y = THREE.MathUtils.lerp(
        rootRef.current.rotation.y,
        targetRot.current.y + px,
        dt * 3.2
      );
      rootRef.current.rotation.x = THREE.MathUtils.lerp(
        rootRef.current.rotation.x,
        targetRot.current.x - py,
        dt * 3.2
      );
    }

    if (phoneRef.current) {
      const targetPhoneZ = mode === 'mirror' ? 1.1 : 0.92;
      phoneRef.current.position.z = THREE.MathUtils.lerp(phoneRef.current.position.z, targetPhoneZ, dt * 4);
      phoneRef.current.rotation.z = THREE.MathUtils.lerp(
        phoneRef.current.rotation.z,
        mode === 'mirror' ? -1.45 : -0.16,
        dt * 4
      );
    }

    updateWaveMesh(wave1Ref.current, t, 0);
    updateWaveMesh(wave2Ref.current, t, 0.33);
    updateWaveMesh(wave3Ref.current, t, 0.66);
  });

  function updateWaveMesh(mesh: THREE.Mesh | null, t: number, offset: number) {
    if (!mesh) return;
    const phase = (t * 0.65 + offset) % 1;
    const scale = 0.6 + phase * 1.15;
    mesh.scale.set(scale, scale, 1);
    (mesh.material as THREE.MeshBasicMaterial).opacity = (1 - phase) * 0.42;
  }

  return (
    <group ref={rootRef} position={[0, -0.05, 0]}>
      <Float speed={1.5} rotationIntensity={0.08} floatIntensity={0.22}>
        <group position={[0.42, 0.22, -0.55]}>
          <RoundedBox args={[3.55, 2.08, 0.1]} radius={0.08} smoothness={4}>
            <meshStandardMaterial color="#181920" metalness={0.85} roughness={0.28} />
          </RoundedBox>
          <RoundedBox args={[3.59, 2.12, 0.05]} radius={0.09} smoothness={4} position={[0, 0, -0.02]}>
            <meshStandardMaterial color="#D9B454" metalness={0.92} roughness={0.24} />
          </RoundedBox>
          <mesh position={[0, 0, 0.056]}>
            <planeGeometry args={[3.35, 1.88]} />
            <meshStandardMaterial
              color="#0B0D14"
              emissive={accentHex}
              emissiveIntensity={mode === 'cast' ? 0.14 : 0.22}
              roughness={0.2}
              metalness={0.1}
            />
          </mesh>
          <mesh position={[0, -1.24, 0]}>
            <cylinderGeometry args={[0.04, 0.05, 0.4, 20]} />
            <meshStandardMaterial color="#D9B454" metalness={0.9} roughness={0.25} />
          </mesh>
          <RoundedBox args={[1.15, 0.05, 0.38]} radius={0.02} smoothness={2} position={[0, -1.43, 0]}>
            <meshStandardMaterial color="#181920" metalness={0.8} roughness={0.3} />
          </RoundedBox>
        </group>
      </Float>

      <group position={[-0.35, -0.05, 0.18]} rotation={[0, 0.42, 0]}>
        <mesh ref={wave1Ref}>
          <ringGeometry args={[0.26, 0.295, 48]} />
          <meshBasicMaterial color={accentHex} transparent opacity={0.35} side={THREE.DoubleSide} />
        </mesh>
        <mesh ref={wave2Ref}>
          <ringGeometry args={[0.26, 0.295, 48]} />
          <meshBasicMaterial color={accentHex} transparent opacity={0.25} side={THREE.DoubleSide} />
        </mesh>
        <mesh ref={wave3Ref}>
          <ringGeometry args={[0.26, 0.295, 48]} />
          <meshBasicMaterial color={accentHex} transparent opacity={0.18} side={THREE.DoubleSide} />
        </mesh>
      </group>

      <Float speed={2} rotationIntensity={0.12} floatIntensity={0.28}>
        <group ref={phoneRef} position={[-1.08, -0.28, 0.92]} rotation={[0.05, 0.46, -0.16]}>
          <RoundedBox args={[0.78, 1.56, 0.085]} radius={0.075} smoothness={4}>
            <meshStandardMaterial color="#12131A" metalness={0.9} roughness={0.22} />
          </RoundedBox>
          <RoundedBox args={[0.81, 1.59, 0.045]} radius={0.08} smoothness={4} position={[0, 0, -0.015]}>
            <meshStandardMaterial color="#E5B95C" metalness={0.95} roughness={0.2} />
          </RoundedBox>
          <mesh position={[0, 0, 0.045]}>
            <planeGeometry args={[0.68, 1.44]} />
            <meshStandardMaterial
              color={mode === 'cast' ? '#060506' : '#10131C'}
              emissive={mode === 'cast' ? '#060506' : accentHex}
              emissiveIntensity={mode === 'cast' ? 0.02 : 0.25}
              roughness={0.12}
              metalness={0.15}
            />
          </mesh>
          <mesh position={[0, 0.24, 0.05]}>
            <circleGeometry args={[0.14, 32]} />
            <meshBasicMaterial color={accentHex} transparent opacity={mode === 'cast' ? 0.55 : 0.85} />
          </mesh>
        </group>
      </Float>
    </group>
  );
}

function LuxuryHardwareFallback({ mode }: { mode: CastModeKey }) {
  const spec = MODE_SPECS[mode];
  const imgSrc =
    mode === 'cast'
      ? './assets/showcase/hero-stage.jpg'
      : mode === 'mirror'
        ? './assets/showcase/touch-mirror.jpg'
        : './assets/showcase/quick-send.jpg';

  return (
    <div className="luxury-glass luxury-gold-border relative h-[360px] w-full overflow-hidden rounded-3xl sm:h-[430px]">
      <img
        src={imgSrc}
        alt={spec.title}
        className="h-full w-full object-cover transition-opacity duration-500"
      />
      <div
        className="pointer-events-none absolute inset-0"
        style={{
          background:
            'linear-gradient(180deg, rgba(5,5,7,0.22) 0%, rgba(5,5,7,0.12) 45%, rgba(5,5,7,0.88) 100%)',
        }}
      />

      <div className="absolute top-4 left-4 right-4 flex items-center justify-between">
        <span className="inline-flex items-center gap-2 rounded-full border border-[#E5B95C]/40 bg-[#060506]/80 px-3 py-1 text-[11px] font-bold tracking-wider text-[#F4DC8B] backdrop-blur-md">
          <span className="h-2 w-2 rounded-full bg-[#2ECC8F]" />
          <span>{spec.tvBadge}</span>
        </span>
        <span className="rounded-full border border-[#E5B95C]/30 bg-[#060506]/80 px-2.5 py-1 text-[10px] font-bold tracking-wider text-[#E5B95C] backdrop-blur-md">
          {spec.tag}
        </span>
      </div>

      <div className="absolute right-5 bottom-5 left-5 flex items-end justify-between gap-4">
        <div>
          <div className="text-lg font-extrabold text-[#F8F6F0] sm:text-xl">{spec.title}</div>
          <div className="mt-0.5 text-xs text-[#D8D4CA]">{spec.highlight}</div>
        </div>
        <img
          src="./assets/logo.png"
          alt="Castly BY RAHUL ROSHIYA"
          className="h-11 w-11 shrink-0 rounded-xl border border-[#E5B95C]/50 object-cover shadow-lg"
        />
      </div>
    </div>
  );
}

export default function Stage3DScene({ mode, reducedMotion }: SceneProps) {
  const [webglReady, setWebglReady] = useState(false);
  const [inView, setInView] = useState(true);
  const wrapRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!reducedMotion) {
      setWebglReady(detectWebGLSupport());
    }
  }, [reducedMotion]);

  useEffect(() => {
    const el = wrapRef.current;
    if (!el || typeof IntersectionObserver === 'undefined') return;
    const obs = new IntersectionObserver(
      ([entry]) => setInView(entry.isIntersecting),
      { threshold: 0.05 }
    );
    obs.observe(el);
    return () => obs.disconnect();
  }, [webglReady]);

  if (reducedMotion || !webglReady) {
    return <LuxuryHardwareFallback mode={mode} />;
  }

  return (
    <CanvasErrorBoundary fallback={<LuxuryHardwareFallback mode={mode} />}>
      <div
        ref={wrapRef}
        className="luxury-glass luxury-gold-border relative h-[360px] w-full overflow-hidden rounded-3xl sm:h-[430px]"
      >
        <div className="pointer-events-none absolute top-4 left-4 z-10 flex items-center gap-2 rounded-full border border-[#E5B95C]/30 bg-[#060506]/80 px-3 py-1 text-[11px] font-semibold tracking-wide text-[#F4DC8B] backdrop-blur-md">
          <span
            className={`h-2 w-2 rounded-full ${
              mode === 'hotspot' ? 'bg-[#2ECC8F]' : 'bg-[#E5B95C]'
            } animate-pulse`}
          />
          <span>Interactive 3D Stage • Move Pointer</span>
        </div>

        <Canvas
          frameloop={inView ? 'always' : 'never'}
          camera={{ position: [0, 0.15, 4.35], fov: 38 }}
          dpr={[1, 2]}
        >
          <color attach="background" args={['#060609']} />
          <ambientLight intensity={0.65} />
          <directionalLight position={[4, 5, 5]} intensity={2.2} color="#FFF4D8" />
          <pointLight position={[-3, -1, 3]} intensity={1.8} color="#E5B95C" />
          <pointLight position={[2, 2, -2]} intensity={0.9} color="#F4DC8B" />
          <WirelessDiorama mode={mode} />
        </Canvas>

        <div className="bg-bottom-scrim pointer-events-none absolute inset-x-0 bottom-0 h-16" />
      </div>
    </CanvasErrorBoundary>
  );
}
